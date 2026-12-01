// ArkTS ⇄ Kotlin 的桥接点（napi 包装层）。
//
// 目前有三条通道：
//   1. MainArkUIViewController：把 Compose 挂到 ArkUI 容器上；
//   2. handleBack：系统返回键先问 Compose 页面栈；
//   3. 分享 / 账号 / 系统栏 / 选图：Kotlin 通过 pwRegisterBridge 拿到 C 函数指针，
//      这里再回调 ArkTS 注册的 JS 函数，由 ArkTS 调系统 Share Kit / Account Kit / 相册。
#include "libkn_api.h"
#include "napi/native_api.h"
#include "hilog/log.h"
#include <rawfile/raw_file_manager.h>
#include <dlfcn.h>
#include <cstring>
#include <cstdint>

// Avoid a compile failure when the project side does not define LOG_DOMAIN
#ifndef LOG_DOMAIN
#define LOG_DOMAIN 0x0000
#endif

extern "C" int pwHandleBack();

static napi_env g_env = nullptr;

// Compose 的 UI 线程不是 ArkTS 的 JS 线程，napi 函数必须通过 threadsafe function 回到 JS 线程，
// 直接在别的线程 napi_call_function 会静默失败（曾经表现为「点分享没反应」）。
struct SharePayload {
    char* title;
    char* text;
};

static void ShareCallJs(napi_env env, napi_value js_cb, void* /*context*/, void* data) {
    if (env == nullptr || js_cb == nullptr) {
        return;
    }
    auto* payload = static_cast<SharePayload*>(data);
    napi_value argv[2];
    napi_create_string_utf8(env, payload == nullptr || payload->title == nullptr ? "" : payload->title,
                            NAPI_AUTO_LENGTH, &argv[0]);
    napi_create_string_utf8(env, payload == nullptr || payload->text == nullptr ? "" : payload->text,
                            NAPI_AUTO_LENGTH, &argv[1]);
    napi_value result = nullptr;
    napi_call_function(env, nullptr, js_cb, 2, argv, &result);
    if (payload != nullptr) {
        delete[] payload->title;
        delete[] payload->text;
        delete payload;
    }
}

static void AccountCallJs(napi_env env, napi_value js_cb, void* /*context*/, void* /*data*/) {
    if (env == nullptr || js_cb == nullptr) {
        return;
    }
    napi_value result = nullptr;
    napi_call_function(env, nullptr, js_cb, 0, nullptr, &result);
}

/// 选图不需要传参：ArkTS 的 handler 自己弹系统相册，选完再回调 imagePicked。
static void ImagePickCallJs(napi_env env, napi_value js_cb, void* /*context*/, void* /*data*/) {
    if (env == nullptr || js_cb == nullptr) {
        return;
    }
    napi_value result = nullptr;
    napi_call_function(env, nullptr, js_cb, 0, nullptr, &result);
}

static void SystemBarCallJs(napi_env env, napi_value js_cb, void* /*context*/, void* data) {
    if (env == nullptr || js_cb == nullptr) {
        return;
    }
    bool dark = reinterpret_cast<intptr_t>(data) != 0;
    napi_value argv[1];
    napi_get_boolean(env, dark, &argv[0]);
    napi_value result = nullptr;
    napi_call_function(env, nullptr, js_cb, 1, argv, &result);
}

static napi_threadsafe_function g_share_tsfn = nullptr;
static napi_threadsafe_function g_account_tsfn = nullptr;
static napi_threadsafe_function g_system_bar_tsfn = nullptr;
static napi_threadsafe_function g_image_pick_tsfn = nullptr;

static napi_value HandleBack(napi_env env, napi_callback_info info) {
    napi_value result;
    napi_get_boolean(env, pwHandleBack() != 0, &result);
    return result;
}

static napi_value SetStorageDir(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        size_t len = 0;
        napi_get_value_string_utf8(env, args[0], nullptr, 0, &len);
        if (len > 0) {
            char* buf = new char[len + 1];
            napi_get_value_string_utf8(env, args[0], buf, len + 1, &len);
            pwSetStorageDir(buf);
            delete[] buf;
        }
    }
    return nullptr;
}

/// 把 ArkTS 传入的 JS 函数包成 threadsafe function：Compose 的 UI 线程可以直接触发它。
static napi_threadsafe_function MakeTsfn(napi_env env, napi_value fn, napi_threadsafe_function_call_js cb) {
    napi_threadsafe_function tsfn = nullptr;
    napi_value name = nullptr;
    napi_create_string_utf8(env, "plume-bridge", NAPI_AUTO_LENGTH, &name);
    napi_create_threadsafe_function(env, fn, nullptr, name, 0, 1, nullptr, nullptr, nullptr, cb, &tsfn);
    return tsfn;
}

/// ArkTS 注册「分享」回调：把标题与正文交给系统分享面板。
static napi_value SetShareHandler(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        napi_valuetype type = napi_undefined;
        napi_typeof(env, args[0], &type);
        if (type == napi_function) {
            if (g_share_tsfn != nullptr) {
                napi_release_threadsafe_function(g_share_tsfn, napi_tsfn_release);
                g_share_tsfn = nullptr;
            }
            g_share_tsfn = MakeTsfn(env, args[0], ShareCallJs);
        }
    }
    return nullptr;
}

/// ArkTS 注册「账号登录」回调：拉起系统华为账号面板。
static napi_value SetAccountHandler(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        napi_valuetype type = napi_undefined;
        napi_typeof(env, args[0], &type);
        if (type == napi_function) {
            if (g_account_tsfn != nullptr) {
                napi_release_threadsafe_function(g_account_tsfn, napi_tsfn_release);
                g_account_tsfn = nullptr;
            }
            g_account_tsfn = MakeTsfn(env, args[0], AccountCallJs);
        }
    }
    return nullptr;
}

/// ArkTS 注册「系统栏外观」回调：由它设置状态栏 / 导航栏底色与图标明暗。
static napi_value SetSystemBarHandler(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        napi_valuetype type = napi_undefined;
        napi_typeof(env, args[0], &type);
        if (type == napi_function) {
            if (g_system_bar_tsfn != nullptr) {
                napi_release_threadsafe_function(g_system_bar_tsfn, napi_tsfn_release);
                g_system_bar_tsfn = nullptr;
            }
            g_system_bar_tsfn = MakeTsfn(env, args[0], SystemBarCallJs);
        }
    }
    return nullptr;
}

/// ArkTS 注册「选图」回调：由它弹系统相册并把结果回调给 imagePicked。
static napi_value SetImagePickHandler(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        napi_valuetype type = napi_undefined;
        napi_typeof(env, args[0], &type);
        if (type == napi_function) {
            if (g_image_pick_tsfn != nullptr) {
                napi_release_threadsafe_function(g_image_pick_tsfn, napi_tsfn_release);
                g_image_pick_tsfn = nullptr;
            }
            g_image_pick_tsfn = MakeTsfn(env, args[0], ImagePickCallJs);
        }
    }
    return nullptr;
}

// ---- 反向注册：把 C 函数指针交给 Kotlin（见 OhosBridge.kt）----
extern "C" void pwRegisterBridge(void* share, void* signIn, void* systemBar, void* imagePick);

static void BridgeShare(char* title, char* text) {
    if (g_share_tsfn == nullptr) {
        return;
    }
    auto* payload = new SharePayload{strdup(title == nullptr ? "" : title), strdup(text == nullptr ? "" : text)};
    if (napi_call_threadsafe_function(g_share_tsfn, payload, napi_tsfn_nonblocking) != napi_ok) {
        delete[] payload->title;
        delete[] payload->text;
        delete payload;
    }
}

static void BridgeSignIn() {
    if (g_account_tsfn != nullptr) {
        napi_call_threadsafe_function(g_account_tsfn, nullptr, napi_tsfn_nonblocking);
    }
}

static void BridgeSystemBar(int dark) {
    if (g_system_bar_tsfn != nullptr) {
        void* data = reinterpret_cast<void*>(static_cast<intptr_t>(dark));
        napi_call_threadsafe_function(g_system_bar_tsfn, data, napi_tsfn_nonblocking);
    }
}

static void BridgeImagePick() {
    if (g_image_pick_tsfn != nullptr) {
        napi_call_threadsafe_function(g_image_pick_tsfn, nullptr, napi_tsfn_nonblocking);
    }
}

extern "C" int pwInvokeShare(char* title, char* text) {
    if (g_share_tsfn == nullptr) {
        return 0;
    }
    auto* payload = new SharePayload{strdup(title == nullptr ? "" : title), strdup(text == nullptr ? "" : text)};
    napi_status status = napi_call_threadsafe_function(g_share_tsfn, payload, napi_tsfn_nonblocking);
    if (status != napi_ok) {
        delete[] payload->title;
        delete[] payload->text;
        delete payload;
        return 0;
    }
    return 1;
}

extern "C" int pwInvokeSignIn() {
    if (g_account_tsfn == nullptr) {
        return 0;
    }
    return napi_call_threadsafe_function(g_account_tsfn, nullptr, napi_tsfn_nonblocking) == napi_ok ? 1 : 0;
}

/// Kotlin 通过 dlsym 调这里：dark=1 深色主题（白图标 + 深底色），0 浅色主题。
extern "C" int pwInvokeSystemBar(int dark) {
    if (g_system_bar_tsfn == nullptr) {
        return 0;
    }
    void* data = reinterpret_cast<void*>(static_cast<intptr_t>(dark));
    return napi_call_threadsafe_function(g_system_bar_tsfn, data, napi_tsfn_nonblocking) == napi_ok ? 1 : 0;
}

static napi_value AccountResult(napi_env env, napi_callback_info info) {
    size_t argc = 4;
    napi_value args[4] = {nullptr, nullptr, nullptr, nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);

    int32_t code = 0;
    if (argc >= 1) {
        napi_get_value_int32(env, args[0], &code);
    }

    auto readString = [&](size_t index) -> char* {
        if (argc <= index) {
            return nullptr;
        }
        size_t len = 0;
        if (napi_get_value_string_utf8(env, args[index], nullptr, 0, &len) != napi_ok) {
            return nullptr;
        }
        char* buf = new char[len + 1];
        napi_get_value_string_utf8(env, args[index], buf, len + 1, &len);
        return buf;
    };

    char* id = readString(1);
    char* nickname = readString(2);
    char* message = readString(3);
    pwOnAccountResult(code, id, nickname, message);
    delete[] id;
    delete[] nickname;
    delete[] message;
    return nullptr;
}

/// ArkTS 选图结果回调：code=1 成功（path 为沙箱文件绝对路径），0 取消，2 失败（path 为错误信息）。
static napi_value ImagePicked(napi_env env, napi_callback_info info) {
    size_t argc = 3;
    napi_value args[3] = {nullptr, nullptr, nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);

    int32_t code = 0;
    if (argc >= 1) {
        napi_get_value_int32(env, args[0], &code);
    }

    auto readString = [&](size_t index) -> char* {
        if (argc <= index) {
            return nullptr;
        }
        size_t len = 0;
        if (napi_get_value_string_utf8(env, args[index], nullptr, 0, &len) != napi_ok) {
            return nullptr;
        }
        char* buf = new char[len + 1];
        napi_get_value_string_utf8(env, args[index], buf, len + 1, &len);
        return buf;
    };

    char* name = readString(1);
    char* extra = readString(2);
    // libkn_api.h 里已按 Kotlin/Native 导出的签名声明（libkn_KInt + void*）。
    pwOnImagePicked(static_cast<libkn_KInt>(code), reinterpret_cast<void*>(name), reinterpret_cast<void*>(extra));
    delete[] name;
    delete[] extra;
    return nullptr;
}

static napi_value MainArkUIViewController(napi_env env, napi_callback_info info) {
    g_env = env;
    return reinterpret_cast<napi_value>(MainArkUIViewController(env));
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    g_env = env;
    androidx_compose_ui_arkui_init(env, exports);
    // 把桥函数交给 Kotlin：Kotlin 不再 dlsym（napi 模块符号默认不进全局作用域）。
    pwRegisterBridge(reinterpret_cast<void*>(&BridgeShare), reinterpret_cast<void*>(&BridgeSignIn),
                     reinterpret_cast<void*>(&BridgeSystemBar), reinterpret_cast<void*>(&BridgeImagePick));
    napi_property_descriptor desc[] = {
        {"MainArkUIViewController", nullptr, MainArkUIViewController, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"handleBack", nullptr, HandleBack, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setStorageDir", nullptr, SetStorageDir, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setShareHandler", nullptr, SetShareHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setAccountHandler", nullptr, SetAccountHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"accountResult", nullptr, AccountResult, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setSystemBarHandler", nullptr, SetSystemBarHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setImagePickHandler", nullptr, SetImagePickHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"imagePicked", nullptr, ImagePicked, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module demoModule = {
    .nm_version = 1,
    .nm_flags = 0,
    .nm_filename = nullptr,
    .nm_register_func = Init,
    .nm_modname = "entry",
    .nm_priv = ((void*)0),
    .reserved = { 0 },
};

extern "C" __attribute__((constructor)) void RegisterEntryModule(void)
{
    napi_module_register(&demoModule);
}

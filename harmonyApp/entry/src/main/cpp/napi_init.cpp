// ArkTS ⇄ Kotlin 的桥接点（napi 包装层）。
//
// 目前有三条通道：
//   1. MainArkUIViewController：把 Compose 挂到 ArkUI 容器上；
//   2. handleBack：系统返回键先问 Compose 页面栈；
//   3. 分享 / 账号：Kotlin 侧通过 dlsym 找到 pwInvokeShare / pwInvokeSignIn，
//      这里再回调 ArkTS 注册的 JS 函数，由 ArkTS 调系统 Share Kit / Account Kit。
#include "libkn_api.h"
#include "napi/native_api.h"
#include "hilog/log.h"
#include <rawfile/raw_file_manager.h>
#include <dlfcn.h>

// Avoid a compile failure when the project side does not define LOG_DOMAIN
#ifndef LOG_DOMAIN
#define LOG_DOMAIN 0x0000
#endif

extern "C" int pwHandleBack();

static napi_env g_env = nullptr;
static napi_ref g_share_cb = nullptr;
static napi_ref g_account_cb = nullptr;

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

/// ArkTS 注册「分享」回调：把标题与正文交给系统分享面板。
static napi_value SetShareHandler(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc >= 1) {
        napi_valuetype type = napi_undefined;
        napi_typeof(env, args[0], &type);
        if (type == napi_function) {
            if (g_share_cb != nullptr) {
                napi_delete_reference(env, g_share_cb);
                g_share_cb = nullptr;
            }
            napi_create_reference(env, args[0], 1, &g_share_cb);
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
            if (g_account_cb != nullptr) {
                napi_delete_reference(env, g_account_cb);
                g_account_cb = nullptr;
            }
            napi_create_reference(env, args[0], 1, &g_account_cb);
        }
    }
    return nullptr;
}

extern "C" int pwInvokeShare(char* title, char* text) {
    if (g_env == nullptr || g_share_cb == nullptr) {
        return 0;
    }
    napi_value fn = nullptr;
    if (napi_get_reference_value(g_env, g_share_cb, &fn) != napi_ok || fn == nullptr) {
        return 0;
    }
    napi_value argv[2];
    napi_create_string_utf8(g_env, title == nullptr ? "" : title, NAPI_AUTO_LENGTH, &argv[0]);
    napi_create_string_utf8(g_env, text == nullptr ? "" : text, NAPI_AUTO_LENGTH, &argv[1]);
    napi_value result = nullptr;
    napi_status status = napi_call_function(g_env, nullptr, fn, 2, argv, &result);
    return status == napi_ok ? 1 : 0;
}

extern "C" int pwInvokeSignIn() {
    if (g_env == nullptr || g_account_cb == nullptr) {
        return 0;
    }
    napi_value fn = nullptr;
    if (napi_get_reference_value(g_env, g_account_cb, &fn) != napi_ok || fn == nullptr) {
        return 0;
    }
    napi_value result = nullptr;
    napi_status status = napi_call_function(g_env, nullptr, fn, 0, nullptr, &result);
    return status == napi_ok ? 1 : 0;
}

/// ArkTS 把登录结果回传给 Kotlin：accountResult(code, id, nickname, message)。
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

static napi_value MainArkUIViewController(napi_env env, napi_callback_info info) {
    g_env = env;
    return reinterpret_cast<napi_value>(MainArkUIViewController(env));
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    g_env = env;
    androidx_compose_ui_arkui_init(env, exports);
    napi_property_descriptor desc[] = {
        {"MainArkUIViewController", nullptr, MainArkUIViewController, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"handleBack", nullptr, HandleBack, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setStorageDir", nullptr, SetStorageDir, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setShareHandler", nullptr, SetShareHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"setAccountHandler", nullptr, SetAccountHandler, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"accountResult", nullptr, AccountResult, nullptr, nullptr, nullptr, napi_default, nullptr},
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

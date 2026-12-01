import { ArkUIViewController, Compose } from '@cpf-kmp-cmp/compose';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor as utd } from '@kit.ArkData';
import { authentication } from '@kit.AccountKit';
import { common, ConfigurationConstant } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { window } from '@kit.ArkUI';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import nativeApi from 'libentry.so';

const DOMAIN = 0x0000;

@Entry
@Component
struct Index {
  private controller: ArkUIViewController | undefined = undefined;

  @State errorMessage: string = 'Native module not ready';

  aboutToAppear() {
    if (nativeApi === undefined) {
      hilog.error(DOMAIN, 'Compose', 'nativeApi is undefined, cannot create controller');
      this.errorMessage = 'nativeApi is undefined';
      return;
    }
    try {
      // 文档数据落在应用沙箱（context.filesDir），卸载应用即清除。
      if (nativeApi.setStorageDir) {
        nativeApi.setStorageDir(getContext(this).filesDir);
      }
      this.controller = nativeApi.MainArkUIViewController() as ArkUIViewController;
      // 分享与账号由 ArkTS 调系统 Kit，Kotlin 侧只给出「要分享什么 / 要登录」。
      if (nativeApi.setShareHandler) {
        nativeApi.setShareHandler((title: string, text: string) => this.doShare(title, text));
      }
      if (nativeApi.setAccountHandler) {
        nativeApi.setAccountHandler(() => this.doSignIn());
      }
      // 系统栏（状态栏 / 底部手势条）图标明暗跟随应用主题：
      // 底色由 Compose 根背景铺到屏幕边缘，这里只负责图标颜色。
      hilog.info(DOMAIN, 'Theme', 'setSystemBarHandler present=%{public}s', String(!!nativeApi.setSystemBarHandler));
      if (nativeApi.setSystemBarHandler) {
        nativeApi.setSystemBarHandler((dark: boolean) => this.applySystemBar(dark));
      }
      // 插图：Compose 侧点「插入图片」→ 这里弹系统相册 → 复制进沙箱 → 回调 imagePicked。
      if (nativeApi.setImagePickHandler) {
        nativeApi.setImagePickHandler(() => this.doPickImage());
      }
      this.applySystemBar(this.isSystemDark());
      const state = this.controller ? 'created' : 'not_created';
      hilog.info(DOMAIN, 'Compose', 'controller init state: %{public}s', state);
      if (!this.controller) {
        this.errorMessage = 'Controller creation failed (returned null)';
      }
    } catch (e) {
      hilog.error(DOMAIN, 'Compose', 'Exception creating controller: %{public}s', JSON.stringify(e));
      this.errorMessage = 'Exception creating controller: ' + JSON.stringify(e);
    }
  }

  /**
   * 弹系统相册选一张图，并复制进应用沙箱 `filesDir/images/`。
   *
   * 为什么复制：正文只保存 `image://<id>`，重开笔记要能读回字节；
   * 相册 uri 的授权是临时的，不能当作长期引用。
   */
  private async doPickImage(): Promise<void> {
    try {
      const options = new photoAccessHelper.PhotoSelectOptions();
      options.MIMEType = photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
      options.maxSelectNumber = 1;
      const picker = new photoAccessHelper.PhotoViewPicker();
      const result = await picker.select(options);
      const uri = result.photoUris.length > 0 ? result.photoUris[0] : '';
      if (!uri) {
        nativeApi.imagePicked(0, '', '');
        return;
      }
      const dir = getContext(this).filesDir + '/images';
      if (!fs.accessSync(dir)) {
        fs.mkdirSync(dir, true);
      }
      const name = 'picked-' + Date.now() + '.bin';
      const dest = dir + '/' + name;
      const file = fs.openSync(uri, fs.OpenMode.READ_ONLY);
      try {
        fs.copyFileSync(file.fd, dest);
      } finally {
        fs.closeSync(file);
      }
      nativeApi.imagePicked(1, name, dest);
    } catch (err) {
      const e = err as BusinessError;
      hilog.error(DOMAIN, 'Image', 'pick failed: %{public}s', JSON.stringify(e));
      nativeApi.imagePicked(2, '', e.message ?? '选择图片失败');
    }
  }

  /** 系统当前是否深色（用于系统栏图标明暗）。 */
  private isSystemDark(): boolean {
    try {
      const ctx = getContext(this) as common.UIAbilityContext;
      const mode = ctx.config.colorMode;
      return mode === ConfigurationConstant.ColorMode.COLOR_MODE_DARK;
    } catch (err) {
      return false;
    }
  }

  /**
   * 系统栏外观：底色保持透明，图标颜色跟随主题。
   * 这样状态栏与底部手势条那条带子的颜色 = Compose 根背景 = 页面底色。
   */
  private applySystemBar(dark: boolean): void {
    hilog.info(DOMAIN, 'Theme', 'applySystemBar dark=%{public}s', String(dark));
    try {
      window.getLastWindow(getContext(this)).then((win: window.Window) => {
        hilog.info(DOMAIN, 'Theme', 'got window, applying colors');
        win.setWindowSystemBarProperties({
          statusBarColor: dark ? '#0F1218' : '#F7F8FC',
          navigationBarColor: dark ? '#0F1218' : '#F7F8FC',
          statusBarContentColor: dark ? '#FFFFFF' : '#000000',
          navigationBarContentColor: dark ? '#FFFFFF' : '#000000'
        }).then(() => {
          hilog.info(DOMAIN, 'Theme', 'system bar properties applied');
        }).catch((err: BusinessError) => {
          hilog.warn(DOMAIN, 'Theme', 'setWindowSystemBarProperties failed: %{public}s', JSON.stringify(err));
        });
      }).catch((err: BusinessError) => {
        hilog.warn(DOMAIN, 'Theme', 'getLastWindow failed: %{public}s', JSON.stringify(err));
      });
    } catch (err) {
      hilog.warn(DOMAIN, 'Theme', 'applySystemBar exception: %{public}s', JSON.stringify(err));
    }
  }

  /** 系统分享面板：文本 + 标题，目标应用由系统决定。 */
  private doShare(title: string, text: string): void {
    try {
      const context = getContext(this) as common.UIAbilityContext;
      const data = new systemShare.SharedData({
        utd: utd.UniformDataType.PLAIN_TEXT,
        content: text,
        title: title
      });
      const controller = new systemShare.ShareController(data);
      controller.show(context, {
        previewMode: systemShare.SharePreviewMode.DETAIL,
        selectionMode: systemShare.SelectionMode.SINGLE
      }).catch((err: BusinessError) => {
        hilog.error(DOMAIN, 'Share', 'share failed: %{public}s', JSON.stringify(err));
      });
    } catch (e) {
      hilog.error(DOMAIN, 'Share', 'share exception: %{public}s', JSON.stringify(e));
    }
  }

  /**
   * 华为账号登录（Account Kit）。
   *
   * 需要先在 AppGallery Connect 里创建应用、配置 client_id 与签名证书指纹，
   * 否则 `executeRequest` 会直接失败——失败也会如实回传给 Kotlin 侧展示。
   */
  private doSignIn(): void {
    try {
      const request = new authentication.HuaweiIDProvider().createAuthorizationWithHuaweiIDRequest();
      request.scopes = ['openid'];
      request.state = 'personalwiki';
      const controller = new authentication.AuthenticationController(getContext(this));
      controller.executeRequest(request)
        .then((response: authentication.AuthorizationWithHuaweiIDResponse) => {
          const id = response.data?.openID ?? '';
          const nick = response.data?.nickName ?? '';
          nativeApi.accountResult(1, id, nick, '');
        })
        .catch((err: BusinessError) => {
          hilog.error(DOMAIN, 'Account', 'sign in failed: %{public}s', JSON.stringify(err));
          nativeApi.accountResult(0, '', '', err.message ?? '登录未完成');
        });
    } catch (e) {
      hilog.error(DOMAIN, 'Account', 'sign in exception: %{public}s', JSON.stringify(e));
      nativeApi.accountResult(0, '', '', '账号服务不可用：' + JSON.stringify(e));
    }
  }

  build() {
    Column() {
      if (this.controller) {
        Compose({
          controller: this.controller,
          libraryName: 'entry',
          onBackPressed: () => this.handleBack()
        })
      } else {
        Text(this.errorMessage)
      }
    }
    .width('100%')
    .height('100%')
  }

  onPageHide() {
    if (this.controller) {
      this.controller.onPageHide();
    }
  }

  onPageShow() {
    if (this.controller) {
      this.controller.onPageShow();
    }
  }

  /** ArkUI 页面返回：先问 Compose 页面栈，根页面才交还系统。 */
  onBackPress(): boolean {
    return this.handleBack();
  }

  private handleBack(): boolean {
    if (nativeApi && nativeApi.handleBack) {
      return nativeApi.handleBack();
    }
    return this.controller ? this.controller.onBackPress() : false;
  }
}

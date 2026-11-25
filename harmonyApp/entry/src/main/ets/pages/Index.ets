import { ArkUIViewController, Compose } from '@cpf-kmp-cmp/compose';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor as utd } from '@kit.ArkData';
import { authentication } from '@kit.AccountKit';
import { common } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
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

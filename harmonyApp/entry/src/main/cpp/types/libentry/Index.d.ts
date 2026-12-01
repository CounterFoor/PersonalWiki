export const MainArkUIViewController: () => object;
export const handleBack: () => boolean;
export const setStorageDir: (dir: string) => void;
export const setShareHandler: (handler: (title: string, text: string) => void) => void;
export const setAccountHandler: (handler: () => void) => void;
export const accountResult: (code: number, id: string, nickname: string, message: string) => void;

export const setSystemBarHandler: (cb: (dark: boolean) => void) => void;

export const setImagePickHandler: (cb: () => void) => void;
export const imagePicked: (code: number, name: string, pathOrMessage: string) => void;

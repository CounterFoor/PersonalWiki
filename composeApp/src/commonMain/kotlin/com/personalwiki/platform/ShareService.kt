package com.personalwiki.platform

/**
 * 系统分享。鸿蒙端接 Share Kit（可分享到系统面板里的任意应用），
 * 其他平台暂用占位实现，接口保持不变，后续接 Android Intent / iOS UIActivityViewController。
 */
interface ShareService {
    fun share(title: String, text: String)
}

object NoopShareService : ShareService {
    override fun share(title: String, text: String) = Unit
}

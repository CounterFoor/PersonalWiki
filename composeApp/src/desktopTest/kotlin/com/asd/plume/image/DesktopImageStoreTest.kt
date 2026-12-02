package com.asd.plume.image

import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 桌面端真实落盘实现：[DesktopImageStore] 写本地临时目录，验证
 * 「重启后仍在」所依赖的持久化方式（文件存在、id 可读回、非法 id 拒绝）。
 */
class DesktopImageStoreTest {

    private lateinit var root: File
    private lateinit var store: DesktopImageStore

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("plume-images-test").toFile()
        store = DesktopImageStore(root)
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun savesFileUnderBaseDirectoryAndLoadsItBack() = runTest {
        val bytes = byteArrayOf(1, 2, 3, 4)

        val id = assertNotNull(store.save("shot.png", bytes))

        assertTrue(MarkdownImages.isValidId(id))
        val file = File(root, id)
        assertTrue(file.isFile, "图片应写入 ${file.path}")
        assertContentEquals(bytes, store.load(id))
        assertTrue(store.exists(id))
    }

    @Test
    fun newInstanceReadsPreviouslySavedImage() = runTest {
        // 模拟重启：换一个 store 实例，仍然按 id 读回
        val id = assertNotNull(store.save("shot.png", byteArrayOf(9)))

        val afterRestart = DesktopImageStore(root)

        assertContentEquals(byteArrayOf(9), afterRestart.load(id))
    }

    @Test
    fun duplicateNamesGetDistinctIds() = runTest {
        val first = assertNotNull(store.save("shot.png", byteArrayOf(1)))
        val second = assertNotNull(store.save("shot.png", byteArrayOf(2)))

        assertNotEquals(first, second)
        assertEquals(2, root.listFiles()?.size)
    }

    @Test
    fun rejectsPathTraversalIds() = runTest {
        assertNull(store.load("../plume.db"))
        assertNull(store.load("dir/a.png"))
        assertTrue(!store.exists("../plume.db"))
    }

    @Test
    fun rejectsEmptyImage() = runTest {
        assertNull(store.save("shot.png", ByteArray(0)))
    }

    @Test
    fun deleteRemovesFile() = runTest {
        val id = assertNotNull(store.save("shot.png", byteArrayOf(1)))

        store.delete(id)

        assertNull(store.load(id))
        assertTrue(!File(root, id).exists())
    }

    @Test
    fun defaultDirectoryIsInsideAppDataDir() {
        // Windows 适配：图片目录跟随数据库，落在各系统惯例的应用数据目录（%APPDATA%\ASD\Plume\images），
        // 不再是老的 ~/.plume/images
        val dir = DesktopImageStore.defaultImagesDir()
        val normalized = dir.path.replace('\\', '/')

        assertTrue(normalized.endsWith("/Plume/images") || normalized.endsWith("/plume/images"), normalized)
    }
}

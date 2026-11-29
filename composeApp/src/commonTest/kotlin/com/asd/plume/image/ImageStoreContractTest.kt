package com.asd.plume.image

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ImageStore 契约测试：用内存假实现覆盖「保存 → 读回 → 删除」与全部失败分支，
 * 这样平台实现（桌面 / Android）只需要各自补一条真实落盘的冒烟用例。
 */
class ImageStoreContractTest {

    private class FakeImageStore(
        override val isSupported: Boolean = true,
        private val failSave: Boolean = false
    ) : ImageStore {
        val files = mutableMapOf<String, ByteArray>()
        private var tick = 0L

        override suspend fun save(fileName: String, bytes: ByteArray): String? {
            if (failSave) return null
            val candidate = MarkdownImages.newId(1_000L + tick, fileName)
            tick++
            val id = MarkdownImages.nextAvailableId(candidate) { files.containsKey(it) }
            files[id] = bytes
            return id
        }

        override suspend fun load(id: String): ByteArray? = files[id]

        override suspend fun delete(id: String) {
            files.remove(id)
        }

        override suspend fun exists(id: String): Boolean = files.containsKey(id)
    }

    @Test
    fun saveLoadDeleteRoundTrip() = runTest {
        val store = FakeImageStore()
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        val id = assertNotNull(store.save("shot.png", bytes))
        assertTrue(MarkdownImages.isValidId(id))
        assertContentEquals(bytes, store.load(id))
        assertTrue(store.exists(id))
        store.delete(id)
        assertNull(store.load(id))
        assertTrue(!store.exists(id))
    }

    @Test
    fun duplicateFileNamesDoNotCollide() = runTest {
        val store = FakeImageStore()

        val first = store.save("shot.png", byteArrayOf(1))!!
        val second = store.save("shot.png", byteArrayOf(2))!!

        assertNotEquals(first, second)
        assertContentEquals(byteArrayOf(1), store.load(first))
        assertContentEquals(byteArrayOf(2), store.load(second))
    }

    @Test
    fun serviceImportsImageAndBuildsMarkdownReference() = runTest {
        val store = FakeImageStore()
        val service = MarkdownImageService(store)
        val bytes = byteArrayOf(1, 2, 3)

        val result = assertIs<ImageImportResult.Imported>(service.import("架构 图.png", bytes))

        assertEquals("架构 图", result.markdown.substringAfter("![").substringBefore("]"))
        val ref = MarkdownImages.parseReference(result.markdown)
        assertEquals(result.id, ref?.id)
        assertContentEquals(bytes, service.load(result.id))
    }

    @Test
    fun serviceUsesExplicitAltText() = runTest {
        val service = MarkdownImageService(FakeImageStore())

        val result = assertIs<ImageImportResult.Imported>(service.import("shot.png", byteArrayOf(1), alt = "首页截图"))

        assertEquals("![首页截图](image://${result.id})", result.markdown)
    }

    @Test
    fun serviceRejectsEmptyBytes() = runTest {
        val service = MarkdownImageService(FakeImageStore())

        val result = assertIs<ImageImportResult.Failed>(service.import("shot.png", ByteArray(0)))

        assertTrue(result.message.contains("空"))
    }

    @Test
    fun serviceReportsSaveFailure() = runTest {
        val service = MarkdownImageService(FakeImageStore(failSave = true))

        assertIs<ImageImportResult.Failed>(service.import("shot.png", byteArrayOf(1)))
    }

    @Test
    fun serviceReportsUnsupportedPlatform() = runTest {
        val service = MarkdownImageService(UnsupportedImageStore)

        assertEquals(ImageImportResult.Unsupported, service.import("shot.png", byteArrayOf(1)))
        assertNull(service.load("1-shot.png"))
        assertEquals(false, UnsupportedImageStore.isSupported)
    }
}

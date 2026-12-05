package com.hippo.ehviewer.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadTorrentFileNameTest {
    private val url = "https://example.invalid/files/sample.torrent?source=test"

    @Test fun removesForbiddenCharactersAndPreservesTheArchiveExtension() {
        val result = DownloadTorrentManager.createTorrentFileName(" 例:子\\/*?\"<>|\u0000.zip ", url)
        assertEquals("例子.zip.torrent", result)
    }

    @Test fun blankNamesUseOnlyTheLastPathSegment() {
        for (name in listOf(null, "　", ":*?|")) {
            assertEquals("sample.torrent", DownloadTorrentManager.createTorrentFileName(name, url))
        }
        assertEquals("abc.torrent", DownloadTorrentManager.createTorrentFileName("", "https://example.invalid/a%2Fbc.torrent"))
        assertEquals("download.torrent", DownloadTorrentManager.createTorrentFileName("", "https://example.invalid/"))
        assertEquals("example.torrent", DownloadTorrentManager.createTorrentFileName("example.TORRENT", url))
    }

    @Test fun byteBudgetIncludesSuffixAndNeverSplitsAnEmoji() {
        val exact = "a".repeat(243) + "😀"
        assertEquals("$exact.torrent", DownloadTorrentManager.createTorrentFileName(exact + "x", url))
        val prefix = "a".repeat(244)
        assertEquals("$prefix.torrent", DownloadTorrentManager.createTorrentFileName(prefix + "😀", url))
        val chinese = DownloadTorrentManager.createTorrentFileName("画".repeat(200), url)
        assertEquals("画".repeat(82) + ".torrent", chinese)
        assertTrue(chinese.toByteArray(Charsets.UTF_8).size <= 255)
    }
}

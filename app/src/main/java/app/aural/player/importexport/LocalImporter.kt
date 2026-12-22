package app.aural.player.importexport

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.aural.player.data.AppStore
import app.aural.player.data.TrackNode
import app.aural.player.data.Work
import app.aural.player.data.WorkSource
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.util.UUID

class LocalImporter(private val context: Context, private val store: AppStore) {
    fun importUris(uris: List<Uri>): Work {
        val dest = File(store.localDir(), UUID.randomUUID().toString()).apply { mkdirs() }
        uris.forEach { uri ->
            val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "import.bin"
            context.contentResolver.openInputStream(uri)?.use { input ->
                File(dest, name).outputStream().use { input.copyTo(it) }
            }
        }
        unpackArchives(dest)
        return workFromDir(dest)
    }

    fun importTree(uri: Uri): Work {
        val dest = File(store.localDir(), UUID.randomUUID().toString()).apply { mkdirs() }
        val root = DocumentFile.fromTreeUri(context, uri) ?: error("无法读取文件夹")
        copyTree(root, dest)
        unpackArchives(dest)
        return workFromDir(dest, root.name ?: dest.name)
    }

    fun listLocalWorks(): List<Work> =
        store.localDir().listFiles()?.filter { it.isDirectory }?.map { workFromDir(it) }.orEmpty()

    fun tracksFor(work: Work): List<TrackNode> {
        val dir = File(work.localPath ?: return emptyList())
        return dir.walkTopDown().filter { it.isFile && it.extension.lowercase() in TrackNode.AUDIO_EXT + TrackNode.VIDEO_EXT }
            .map { file ->
                TrackNode(
                    type = if (file.extension.lowercase() in TrackNode.VIDEO_EXT) "video" else "audio",
                    title = file.name,
                    hash = file.absolutePath,
                    mediaStreamUrl = file.toURI().toString()
                )
            }.toList()
    }

    fun subtitleFiles(): List<File> =
        store.subtitleDir().walkTopDown().filter { it.isFile && it.extension.lowercase() in TrackNode.SUB_EXT }.toList()

    fun importSubtitles(uris: List<Uri>): Int {
        var count = 0
        uris.forEach { uri ->
            val name = DocumentFile.fromSingleUri(context, uri)?.name ?: return@forEach
            val target = File(store.subtitleDir(), name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
            if (name.lowercase().endsWith(".zip")) {
                unzip(target, store.subtitleDir())
                target.delete()
            }
            count++
        }
        return count
    }

    private fun workFromDir(dir: File, title: String = dir.name): Work {
        val audioCount = dir.walkTopDown().count { it.isFile && it.extension.lowercase() in TrackNode.AUDIO_EXT }
        return Work(
            id = dir.name.hashCode(),
            title = title,
            source = WorkSource.LOCAL,
            sourceKey = dir.name,
            localPath = dir.absolutePath,
            duration = null,
            circleName = "本地导入 · $audioCount 轨"
        )
    }

    private fun copyTree(node: DocumentFile, dest: File) {
        if (node.isDirectory) {
            node.listFiles().forEach { child ->
                val next = File(dest, child.name ?: "item")
                if (child.isDirectory) {
                    next.mkdirs()
                    copyTree(child, next)
                } else {
                    context.contentResolver.openInputStream(child.uri)?.use { input ->
                        next.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        }
    }

    private fun unpackArchives(dir: File) {
        dir.walkTopDown().filter { it.isFile }.toList().forEach { file ->
            when (file.extension.lowercase()) {
                "zip" -> {
                    unzip(file, file.parentFile ?: dir)
                    file.delete()
                }
                "7z" -> {
                    un7z(file, file.parentFile ?: dir)
                    file.delete()
                }
            }
        }
    }

    private fun unzip(file: File, dest: File) {
        ZipFile.builder().setFile(file).get().use { zip ->
            zip.entries.asSequence().forEach { entry ->
                val out = safeFile(dest, entry.name) ?: return@forEach
                if (entry.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
        }
    }

    private fun un7z(file: File, dest: File) {
        SevenZFile.builder().setFile(file).get().use { seven ->
            var entry = seven.nextEntry
            while (entry != null) {
                val out = safeFile(dest, entry.name)
                if (out != null) {
                    if (entry.isDirectory) out.mkdirs()
                    else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val read = seven.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                }
                entry = seven.nextEntry
            }
        }
    }

    private fun safeFile(dest: File, name: String): File? {
        val out = File(dest, name).canonicalFile
        return if (out.path.startsWith(dest.canonicalPath)) out else null
    }
}

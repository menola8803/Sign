package se.snc.sign

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import java.io.File

/**
 * Filer som syns i telefonens Download-mapp, så att de går att hitta med Filer-appen och andra appar:
 * - Download/Sign/Saved      – signerade dokument (alla signaturfält klara)
 * - Download/Sign/Unsigned   – dokument som inte är klara; flyttas till Saved när de blir klara
 * - Download/Sign/Signature  – signatur 1, 2 och 3 som bilder med genomskinlig bakgrund
 * - Download/Sign/Demo       – demodokument att prova med
 *
 * Skrivs via MediaStore (Android 10+), så ingen extra behörighet behövs. Appen behåller sin egen kopia
 * för förhandsvisning och fortsatt signering. Efter en ominstallation kan appen inte längre ändra filer
 * som den skrev tidigare; de finns kvar och kan öppnas som vanligt.
 */
object PublicFiles {

    const val SAVED = "Saved"
    const val UNSIGNED = "Unsigned"
    const val SIGNATURE = "Signature"
    const val DEMO = "Demo"

    private fun relPath(folder: String) = Environment.DIRECTORY_DOWNLOADS + "/Sign/" + folder + "/"

    private fun mimeOf(f: File) = when (f.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "application/octet-stream"
    }

    private fun safe(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "document" }

    /** En egen fil med samma namn i mappen (för att skriva över i stället för att få "namn (1)"). */
    private fun find(ctx: Context, folder: String, name: String): Uri? = runCatching {
        ctx.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.RELATIVE_PATH}=? AND ${MediaStore.Downloads.DISPLAY_NAME}=?",
            arrayOf(relPath(folder), name), null,
        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)) else null }
    }.getOrNull()

    /** Kopierar filen till Download/Sign/<folder>/<name>. Skriver över en tidigare fil med samma namn. */
    fun write(ctx: Context, folder: String, name: String, src: File): Uri? = runCatching {
        val display = safe(name)
        val existing = find(ctx, folder, display)
        val uri = existing ?: ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, display)
            put(MediaStore.Downloads.MIME_TYPE, mimeOf(src))
            put(MediaStore.Downloads.RELATIVE_PATH, relPath(folder))
            put(MediaStore.Downloads.IS_PENDING, 1)
        }) ?: return@runCatching null
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { o -> src.inputStream().use { it.copyTo(o) } }
        ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        uri
    }.getOrNull()

    fun delete(ctx: Context, uri: Uri) { runCatching { ctx.contentResolver.delete(uri, null, null) } }

    // ---- Dokument ----

    /**
     * Lägger dokumentets filer i rätt mapp: Saved när alla signaturfält är klara, annars Unsigned.
     * Tidigare kopior (t.ex. i Unsigned) tas bort först, så att dokumentet bara finns på ett ställe.
     */
    fun sync(ctx: Context, doc: LibDoc) {
        removeDoc(ctx, doc)
        val done = doc.status == LibDoc.Status.SIGNED && doc.outputs.isNotEmpty()
        val folder = if (done) SAVED else UNSIGNED
        val uris = JSONArray()
        val outs = doc.outputs
        if (outs.isNotEmpty()) {
            for (f in outs) {
                val files = doc.outputFiles(f)
                files.forEachIndexed { i, file ->
                    val name = doc.name + (if (f.images && files.size > 1) "-page%02d".format(i + 1) else "") + "." + file.extension
                    write(ctx, folder, name, file)?.let { uris.put(it.toString()) }
                }
            }
        } else {
            write(ctx, UNSIGNED, doc.name + "." + doc.source.extension, doc.source)?.let { uris.put(it.toString()) }
        }
        doc.setPublic(uris)
    }

    /** Tar bort dokumentets filer i Download/Sign (när dokumentet tas bort eller flyttas). */
    fun removeDoc(ctx: Context, doc: LibDoc) {
        val a = doc.publicUris()
        for (i in 0 until a.length()) delete(ctx, Uri.parse(a.getString(i)))
        doc.setPublic(JSONArray())
    }

    // ---- Signaturer ----

    fun syncSignature(ctx: Context, p: Profile) {
        val sp = ctx.getSharedPreferences("public_files", Context.MODE_PRIVATE)
        sp.getString("sig${p.n}", null)?.let { delete(ctx, Uri.parse(it)) }
        val uri = if (p.hasSignature) write(ctx, SIGNATURE, "Signature ${p.n}.png", p.sigFile) else null
        sp.edit().putString("sig${p.n}", uri?.toString()).apply()
    }

    // ---- Demo ----

    val DEMO_FILES = listOf("Demo-agreement.pdf", "Demo-agreement.docx")

    /** Demodokumenten som följer med appen. */
    fun demoFile(ctx: Context, name: String): File {
        val f = File(File(ctx.cacheDir, "demo").apply { mkdirs() }, name)
        ctx.assets.open("demo/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    /** Lägger demodokumenten i Download/Sign/Demo första gången appen startar. */
    fun installDemo(ctx: Context) {
        val sp = ctx.getSharedPreferences("public_files", Context.MODE_PRIVATE)
        if (sp.getBoolean("demo_v1", false)) return
        for (n in DEMO_FILES) runCatching { write(ctx, DEMO, n, demoFile(ctx, n)) }
        sp.edit().putBoolean("demo_v1", true).apply()
    }
}

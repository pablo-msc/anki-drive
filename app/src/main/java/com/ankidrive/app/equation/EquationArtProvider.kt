package com.ankidrive.app.equation

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.ankidrive.app.anki.math.Equation
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/**
 * Gives Android Auto the equation pictures. It must be exported, because Android Auto reads the
 * picture in its own process. It is read-only, and it only opens a picture whose random name is
 * known, which only the clients of the media session can see.
 */
class EquationArtProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        val name = uri.lastPathSegment.orEmpty()
        if (mode != "r" || !NAME.matches(name)) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(File(folder(context), name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/png"

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        private val NAME = Regex("""[0-9a-f\-]{36}\.png""")
        /** The current card, plus some earlier ones that the car can still be loading. */
        private const val FILES_TO_KEEP = 12

        private fun folder(context: Context) = File(context.cacheDir, "equations")

        /** Saves a picture of [equations] and returns its address, or null if there is none. */
        fun save(context: Context, equations: List<Equation>): String? {
            if (equations.isEmpty()) return null
            return try {
                val bitmap = EquationDrawing.artwork(context, equations) ?: return null
                val folder = folder(context).apply { mkdirs() }
                folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(FILES_TO_KEEP - 1).forEach { it.delete() }
                val file = File(folder, "${UUID.randomUUID()}.png")
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                "content://${context.packageName}.equations/${file.name}"
            } catch (_: Exception) {
                null // The car then shows only the text.
            }
        }
    }
}

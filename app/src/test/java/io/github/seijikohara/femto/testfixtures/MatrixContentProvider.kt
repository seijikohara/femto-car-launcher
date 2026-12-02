package io.github.seijikohara.femto.testfixtures

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/**
 * A read-only fake [ContentProvider] that answers every query with [rows] laid
 * out in the caller's projection order, so a fake states only its rows. Every
 * write is a no-op. Register a subclass with
 * `Robolectric.buildContentProvider(...).create(authority)`; Robolectric
 * instantiates it by class, so a subclass must be a public class with a no-arg
 * constructor.
 */
abstract class MatrixContentProvider : ContentProvider() {
    /**
     * Return the rows for a query over [columns], each a map from column name to
     * value. A column a row leaves out reads as null, the way a provider's null
     * column reads.
     */
    abstract fun rows(columns: Array<out String>): List<Map<String, Any?>>

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection.orEmpty()
        // Read the rows before opening the cursor: a fake whose rows() throws
        // would otherwise leave an unclosed cursor behind.
        val rows = rows(columns)
        return MatrixCursor(columns).apply {
            rows.forEach { row -> addRow(columns.map { column -> row[column] }) }
        }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

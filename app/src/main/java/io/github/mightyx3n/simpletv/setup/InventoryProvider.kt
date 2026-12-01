package io.github.mightyx3n.simpletv.setup

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import io.github.mightyx3n.simpletv.BuildConfig
import io.github.mightyx3n.simpletv.data.Prefs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import io.github.mightyx3n.simpletv.core.Inventory

/**
 * Lets the desktop installer read the TV's inventory over ADB:
 *   adb shell content query --uri content://io.github.mightyx3n.simpletv.setup/inventory
 * Protected by android.permission.DUMP, which the ADB shell has and normal apps can't get.
 */
class InventoryProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val ctx = context!!
        val body = when (uri.lastPathSegment) {
            "inventory" -> Json.encodeToString(Inventory.serializer(), InventoryCollector.collect(ctx))
            "status" -> {
                val p = Prefs.of(ctx)
                buildJsonObject {
                    put("version", BuildConfig.VERSION_NAME)
                    put("versionCode", BuildConfig.VERSION_CODE)
                    put("setupDone", p.setupDone)
                    put("device", InventoryCollector.deviceName())
                    put("disabled", JsonPrimitive(p.disabledPackages.joinToString(",")))
                }.toString()
            }
            else -> "{}"
        }
        // content query prints rows as "Row: 0 json=<value>"; base64 keeps the JSON on one safe line.
        val b64 = android.util.Base64.encodeToString(body.toByteArray(), android.util.Base64.NO_WRAP)
        return MatrixCursor(arrayOf("json")).apply { addRow(arrayOf(b64)) }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

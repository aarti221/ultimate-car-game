package com.strada.game.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Photo-plate catalogue (plates.js): the owner's Photo mode captures. */
object Plates {
    data class Plate(val id: Int, val name: String, val region: String, val crop: Float)

    val all = listOf(
        Plate(2, "Starting grid", "Lago di Sera", .47f),
        Plate(8, "Verona Falco R", "Passo delle Aquile", .73f),
        Plate(5, "Verona Corsa 6S", "Passo delle Aquile", .50f),
        Plate(1, "Verona Falco R", "Passo delle Aquile", .42f),
        Plate(3, "Verona Corsa 6S", "Passo delle Aquile", .56f),
        Plate(6, "Verona Strale 82", "Passo delle Aquile", .50f),
        Plate(7, "Verona Falco R", "Passo delle Aquile", .54f),
        Plate(4, "Verona Corsa 6S", "Passo delle Aquile", .57f),
        Plate(9, "Verona Falco R", "Passo delle Aquile", .51f),
    )

    /** Decodes a plate scaled so its longest side fits [maxPx]; null on failure. */
    fun decode(assets: AssetManager, plate: Plate, maxPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            assets.open("plates/${plate.id}.webp").use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (maxOf(w, h) / 2 >= maxPx) {
                sample *= 2
                w /= 2
                h /= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            assets.open("plates/${plate.id}.webp").use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }
}

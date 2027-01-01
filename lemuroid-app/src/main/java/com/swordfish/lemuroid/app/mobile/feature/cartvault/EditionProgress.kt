package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.nio.file.Files

internal fun editionProgress(
    data: File,
    marker: File,
): String =
    when {
        Files.isSymbolicLink(marker.toPath()) || Files.isSymbolicLink(data.toPath()) ->
            "Cannot verify progress. Keep the original and use a separate cartridge."
        !Files.notExists(data.toPath()) && data.list() == null ->
            "Cannot inspect progress. Check storage access before continuing."
        data.list()?.isNotEmpty() == true ->
            "Existing progress is protected. Use a separate cartridge to try the included saves."
        marker.isFile && marker.length() > 0L ->
            "Starter saves were already applied. Use a separate cartridge to try another set."
        Files.notExists(marker.toPath()) || (marker.isFile && marker.length() == 0L) ->
            "Empty Memory Stick. Selected starter saves can be applied on launch if it stays empty."
        else -> "Progress status unavailable. Check storage before continuing."
    }

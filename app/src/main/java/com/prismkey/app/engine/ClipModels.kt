package com.prismkey.app.engine

import android.graphics.Bitmap
import android.net.Uri

/** An image (photo / screenshot) found on the system clipboard. */
class ClipImage(val uri: Uri, val mime: String, val thumb: Bitmap)

/** What the small glass popup under the clipboard icon shows: a piece of text or an image. */
class ClipPopup(val id: Long, val text: String?, val image: ClipImage?)

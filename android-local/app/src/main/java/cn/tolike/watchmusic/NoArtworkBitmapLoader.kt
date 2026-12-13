package cn.tolike.watchmusic

import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Watch notification artwork must not trigger hidden network requests or decoding. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class NoArtworkBitmapLoader:BitmapLoader {
 override fun supportsMimeType(mimeType:String)=false
 override fun decodeBitmap(data:ByteArray):ListenableFuture<Bitmap> = Futures.immediateFailedFuture(UnsupportedOperationException("Watch build has no artwork"))
 override fun loadBitmap(uri:Uri):ListenableFuture<Bitmap> = Futures.immediateFailedFuture(UnsupportedOperationException("Watch build has no artwork"))
 override fun loadBitmapFromMetadata(metadata:MediaMetadata):ListenableFuture<Bitmap>? = null
}
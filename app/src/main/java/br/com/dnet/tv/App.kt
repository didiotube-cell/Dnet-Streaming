package br.com.dnet.tv

import android.app.Application
import br.com.dnet.tv.util.ImageModule
import coil.ImageLoader
import coil.ImageLoaderFactory

class App : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = ImageModule.imageLoader(this)
}

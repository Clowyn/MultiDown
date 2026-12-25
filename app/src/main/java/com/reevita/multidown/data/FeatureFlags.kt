package com.reevita.multidown.data

object FeatureFlags {
    /**
     * Google Play politikaları gereği YouTube indirme desteği geçici olarak kapalıdır.
     * İleride tekrar açmak için true yapılabilir.
     */
    const val ENABLE_YOUTUBE = false

    const val YOUTUBE_DISABLED_MESSAGE =
        "YouTube içerikleri Google Play politikaları gereği bu sürümde desteklenmemektedir."
}

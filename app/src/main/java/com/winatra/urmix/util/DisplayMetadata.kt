package com.winatra.urmix.util

object DisplayMetadata {
    @JvmStatic
    fun artistName(value: String?): String = value.orEmpty().removeSuffix(" - Topic").trim()
}

package com.feldman.ha

import com.squareup.moshi.Moshi

/**
 * One Moshi for the app. Building one is the expensive part of a small JSON write, and card
 * configs are saved on the main thread every time a card is edited, added or moved.
 */
internal val SharedMoshi: Moshi by lazy { Moshi.Builder().build() }

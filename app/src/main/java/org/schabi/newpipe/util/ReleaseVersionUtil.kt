package org.schabi.newpipe.util

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import org.schabi.newpipe.BuildConfig

object ReleaseVersionUtil {
    /** NewPipe Revamp: number of this build ("…-revamp.25" = 25), or 0 if built by hand. */
    val revampBuild: Int by lazy { buildOfVersion(BuildConfig.VERSION_NAME) }

    /** NewPipe Revamp: only the builds published in GitHub Releases look for updates. */
    val isReleaseApk: Boolean
        get() = revampBuild > 0

    fun buildOfVersion(versionName: String): Int {
        return versionName.substringAfter("-revamp.", "").toIntOrNull() ?: 0
    }

    /** The number of a release tag ("build-25" = 25), or null for any other tag. */
    fun buildOfTag(tag: String?): Int? {
        return tag?.takeIf { it.startsWith("build-") }?.removePrefix("build-")?.toIntOrNull()
    }

    fun isLastUpdateCheckExpired(expiry: Long): Boolean {
        return Instant.ofEpochSecond(expiry) < Instant.now()
    }

    /**
     * Coerce expiry date time in between 6 hours and 72 hours from now
     *
     * @return Epoch second of expiry date time
     */
    fun coerceUpdateCheckExpiry(expiryString: String?): Long {
        val nowPlus6Hours = ZonedDateTime.now().plusHours(6)
        val expiry = expiryString?.let {
            ZonedDateTime.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(it))
                .coerceIn(nowPlus6Hours, nowPlus6Hours.plusHours(66))
        } ?: nowPlus6Hours
        return expiry.toEpochSecond()
    }
}

package com.mremotedroid.app.launch

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.play.core.review.ReviewManagerFactory
import com.mremotedroid.app.data.settings.AppSettings

/**
 * Asks once, ever, for a Google Play rating, through Play's own in-app dialog, and only
 * after the app has proved useful: many sessions over a week. Play decides whether the
 * dialog is actually shown; outside Play installs nothing happens. There is no reminder
 * and no own nag dialog; anyone who wants to rate later uses "Rate the app" in the menu.
 */
object ReviewPrompt {
    private const val MIN_LAUNCHES = 10
    private const val MIN_DAYS_MS = 7L * 24 * 60 * 60 * 1000
    private const val PLAY_ID = "com.mremotedroid.app"

    /** Opens the app's Play Store page (Play app if installed, browser otherwise). */
    fun openStorePage(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PLAY_ID"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(market)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PLAY_ID"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: ActivityNotFoundException) {
                // neither Play nor a browser: nothing sensible to do
            }
        }
    }

    fun maybeAsk(activity: Activity, settings: AppSettings) {
        if (settings.reviewRequested || settings.launches < MIN_LAUNCHES) return
        val first = settings.firstLaunch
        if (first == 0L || System.currentTimeMillis() - first < MIN_DAYS_MS) return
        settings.reviewRequested = true
        runCatching {
            val manager = ReviewManagerFactory.create(activity)
            manager.requestReviewFlow().addOnCompleteListener { request ->
                if (request.isSuccessful && !activity.isFinishing && !activity.isDestroyed) {
                    manager.launchReviewFlow(activity, request.result)
                }
            }
        }.onFailure { Log.w("ReviewPrompt", "review flow unavailable", it) }
    }
}

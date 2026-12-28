@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.aman4india.bitchat.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalScreenTransitionScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Things that arrive (a person, a message, a badge) land with a little weight. */
fun <T> arrivalSpring() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)

/** Continuous motion stops when the person has turned animations off for the device. */
@Composable
fun animationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

/** Lets a conversation's avatar travel from the list into the chat header and back. */
@Composable
fun Modifier.sharedAvatar(conversationId: String): Modifier {
    val transition = LocalSharedTransitionScope.current ?: return this
    val screen = LocalScreenTransitionScope.current ?: return this
    return with(transition) {
        this@sharedAvatar.sharedElement(
            state = rememberSharedContentState(key = "avatar-$conversationId"),
            animatedVisibilityScope = screen
        )
    }
}

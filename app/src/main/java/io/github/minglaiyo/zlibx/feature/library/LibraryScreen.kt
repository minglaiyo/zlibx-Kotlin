package io.github.minglaiyo.zlibx.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.PlaceholderScreen

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    PlaceholderScreen(
        title = stringResource(R.string.library_placeholder_title),
        body = stringResource(R.string.library_placeholder_body),
        modifier = modifier,
    )
}

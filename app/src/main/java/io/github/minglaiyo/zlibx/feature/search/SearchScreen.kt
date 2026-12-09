package io.github.minglaiyo.zlibx.feature.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.PlaceholderScreen

@Composable
fun SearchScreen(modifier: Modifier = Modifier) {
    PlaceholderScreen(
        title = stringResource(R.string.search_placeholder_title),
        body = stringResource(R.string.search_placeholder_body),
        modifier = modifier,
    )
}

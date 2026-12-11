package com.helga.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.helga.android.R
import com.helga.android.data.model.CookedAgo

/** „heute“, „gestern“, „vor 3 Wochen“ … (rezepte A13). */
@Composable
fun cookedAgoText(ago: CookedAgo): String = when (ago) {
    CookedAgo.Today -> stringResource(R.string.cooked_ago_today)
    CookedAgo.Yesterday -> stringResource(R.string.cooked_ago_yesterday)
    is CookedAgo.Days -> pluralStringResource(R.plurals.cooked_ago_days, ago.n, ago.n)
    is CookedAgo.Weeks -> pluralStringResource(R.plurals.cooked_ago_weeks, ago.n, ago.n)
    is CookedAgo.Months -> pluralStringResource(R.plurals.cooked_ago_months, ago.n, ago.n)
}

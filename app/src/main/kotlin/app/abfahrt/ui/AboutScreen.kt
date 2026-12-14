package app.abfahrt.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.abfahrt.R
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type

@Immutable
data class AboutState(
    val provider: String, val lastSuccess: String?, val lastError: String?, val lastErrorAt: String?,
    val validUntil: String, val daysLeft: Int?, val feedDate: String, val feedVersion: String,
)

@Composable
fun AboutScreen(s: AboutState, onBack: () -> Unit, onLegend: () -> Unit, onLink: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.ground).statusBarsPadding().verticalScroll(rememberScrollState())) {
        IconButton(R.drawable.ic_arrow_back, "back", Modifier.padding(start = Space.xs), onClick = onBack)
        Fact(R.drawable.ic_help, "Symbols", "", chevron = true, onClick = onLegend)
        Fact(R.drawable.ic_rss_feed, s.provider, s.lastSuccess ?: "–")
        if (s.lastError != null) Fact(R.drawable.ic_cloud_off, s.lastError, s.lastErrorAt.orEmpty())
        val ending = s.daysLeft != null
        Fact(if (ending) R.drawable.ic_warning else R.drawable.ic_calendar_month, "Valid until ${s.validUntil}", s.daysLeft?.let { if (it < 0) "expired" else if (it == 1) "1 day left" else "$it days left" }.orEmpty(), warn = ending)
        Fact(R.drawable.ic_database, "Feed ${s.feedDate}", s.feedVersion)
        Fact(R.drawable.ic_license, "VBB", "CC BY 4.0") { onLink("https://creativecommons.org/licenses/by/4.0/") }
        Fact(R.drawable.ic_license, "Sofia Sans", "OFL 1.1") { onLink("https://openfontlicense.org/") }
        Fact(R.drawable.ic_license, "Material Symbols", "Apache 2.0") { onLink("https://www.apache.org/licenses/LICENSE-2.0") }
    }
}

@Composable
private fun Fact(@DrawableRes icon: Int, name: String, value: String, warn: Boolean = false, chevron: Boolean = false, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Column(if (onClick == null) Modifier else Modifier.tap(onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Space.l), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
            Symbol(icon, size = 20.dp, tint = if (warn) p.warn else p.inkMuted)
            Label(name, Type.body, p.ink, Modifier.weight(1f), maxLines = 2)
            Label(value, Type.label, if (warn) p.warn else p.inkMuted)
            if (chevron) Symbol(R.drawable.ic_chevron_right, size = 20.dp, tint = p.inkMuted)
        }
        Spacer(Modifier.padding(horizontal = Space.l).fillMaxWidth().height(1.dp).background(p.hairline))
    }
}

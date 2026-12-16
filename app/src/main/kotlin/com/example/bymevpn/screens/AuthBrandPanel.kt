package com.example.bymevpn.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.ShieldLogo
import com.example.bymevpn.components.WinterBrandWordmark
import com.example.bymevpn.components.WinterGarland
import com.example.bymevpn.components.WinterSleighFlyby
import com.example.bymevpn.theme.AppColors

/**
 * Quiet brand header used by both authentication flows.
 * No decorative cards or feature chips: the product mark is the visual anchor.
 */
@Composable
internal fun AuthBrandPanel(
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WinterSleighFlyby(
            modifier = Modifier.fillMaxWidth().height(if (compact) 82.dp else 96.dp)
        )

        ShieldLogo(size = if (compact) 94.dp else 112.dp, isActive = true)

        Spacer(Modifier.height(9.dp))

        WinterBrandWordmark(
            fontSize = 36.sp,
            accentFontSize = 34.sp
        )

        Spacer(Modifier.height(2.dp))
        WinterGarland(
            modifier = Modifier.fillMaxWidth(0.52f).height(13.dp)
        )
    }
}

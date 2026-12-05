package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.ContributionCredit
import com.v2ray.ang.util.Utils

// 「贡献榜」与「赞赏码」两块，样式取自工作区的 unicanta 项目
// (`ui/screen/AboutScreen.kt` 的 SponsorWallCard / SponsorHowToDialog)：折叠的一行标题，
// 展开是四列一格的人头像网格；码放在白底方框里，深色主题下也能扫。
//
// 那两处扣不动的地方只留了一个：unicanta 的榜走后端 RPC，本项目没有后端，榜读
// `assets/contributors.json`，客户端只读、不记账。

/** 榜上一格排几个人：与参考项目一致，四列在手机上每格约 70dp 宽，再挤就看不清了。 */
private const val CREDITS_PER_ROW = 4

/** 一格里头像的直径。 */
private val CreditAvatar = 34.dp

/** 赞赏码的边长：够扫，又不至于把对话框占满。 */
private val SponsorCodeSize = 220.dp

/** 行几何，与 [SettingsItem] 里的设置行保持一致。 */
private val RowMinHeight = 44.dp
private val RowPaddingH = 14.dp
private val RowPaddingV = 9.dp
private val LeadingIcon = 19.dp
private val LeadingGap = 11.dp

/**
 * 应用信息卡片里的「贡献榜」：一行标题，点一下就地展开。
 *
 * 折叠时右边写「N 位」，展开时换成「收起」——两种状态各自说清点一下会怎样。
 * [divider] 保留在标题行下面，与卡片里其它行的画法一致；展开的内容自己再补一条线。
 */
@Composable
fun ContributionBoard(
    credits: List<ContributionCredit>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = RowMinHeight)
            .padding(horizontal = RowPaddingH, vertical = RowPaddingV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_checklist_24dp),
            contentDescription = null,
            modifier = Modifier.size(LeadingIcon),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(LeadingGap))
        Text(
            text = stringResource(R.string.title_contribution_board),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = when {
                expanded -> stringResource(R.string.contribution_board_collapse)
                credits.isNotEmpty() ->
                    stringResource(R.string.contribution_board_expand, credits.size)
                else -> stringResource(R.string.contribution_board_expand_open)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
    }
    SettingsGroupDivider()
    if (expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RowPaddingH, vertical = 10.dp)
        ) {
            if (credits.isEmpty()) {
                Text(
                    text = stringResource(R.string.contribution_board_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                credits.chunked(CREDITS_PER_ROW).forEachIndexed { index, row ->
                    if (index > 0) Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { credit ->
                            CreditCell(credit = credit, modifier = Modifier.weight(1f))
                        }
                        // 最后一行没排满：补空位，免得那几个人被拉宽成一排大格子。
                        repeat(CREDITS_PER_ROW - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        SettingsGroupDivider()
    }
}

/**
 * 榜上的一位：一格 = 首字头像、名字、一句贡献说明。整格可点，有链接时才可点。
 *
 * 头像只画名字首字，不去网上取图：这一页是"关于这个软件"，不该为了几张小图发请求，
 * 也不该把一张 40px 的照片常驻在内存里。
 */
@Composable
private fun CreditCell(credit: ContributionCredit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val link = credit.url?.takeIf { it.isNotBlank() }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = link != null, role = Role.Button) {
                if (link != null) Utils.openUri(context, link)
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(CreditAvatar)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = credit.name.trim().take(1).uppercase(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = credit.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        credit.note?.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 「赞赏码」：一张收款码加一句怎么上榜。
 *
 * 白底是功能需要而不是配色：码本身四周留白不足时，深色主题下扫不出来，所以这里和参考项目
 * 一样固定画在白色方框里，不跟随 `colorScheme`。
 */
@Composable
fun SponsorCodeDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_sponsor_code)) },
        text = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.sponsor_code),
                        contentDescription = stringResource(R.string.sponsor_code_desc),
                        modifier = Modifier.size(SponsorCodeSize)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.sponsor_code_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

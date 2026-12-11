package com.bliss.blisschat.ui.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bliss.blisschat.AppContainer
import com.bliss.blisschat.Session
import com.bliss.blisschat.data.UserProfile
import com.bliss.blisschat.data.economy.Shop
import com.bliss.blisschat.data.economy.ShopItem
import com.bliss.blisschat.data.economy.ShopKind
import com.bliss.blisschat.ui.components.AnimatedHeader
import com.bliss.blisschat.ui.components.BlissBackdrop
import com.bliss.blisschat.ui.components.MakerBadge
import com.bliss.blisschat.ui.components.StyledName
import kotlinx.coroutines.launch

/** Bliss coin shop: nickname styles, animated profile headers and Premium («видодел»). */
@Composable
fun ShopScreen(container: AppContainer, onBack: () -> Unit) {
    val session by container.session.collectAsState()
    val me = (session as? Session.Ready)?.user
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<ShopItem?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        BlissBackdrop(2)
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 130.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                    Text("Блисс коины", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                }
            }
            item {
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("🪙 ${me?.coins ?: 0}", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Коины даются в ленте: +${Shop.COINS_LIKE} за каждый лайк вашему видео, +${Shop.COINS_COMMENT} за первый комментарий другого человека под ним, " +
                                "и +${Shop.COINS_MY_COMMENT} вам за ваш первый комментарий под чужим видео. С одного человека — один раз за видео.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp)) } }
            section("Цвет ника", ShopKind.NICK, me, { confirm = it }, scope, container) { message = it }
            section("Анимированная шапка профиля", ShopKind.HEADER, me, { confirm = it }, scope, container) { message = it }
            section("Премиум", ShopKind.PREMIUM, me, { confirm = it }, scope, container) { message = it }
        }
    }

    confirm?.let { item ->
        AlertDialog(
            onDismissRequest = { confirm = null }, shape = RoundedCornerShape(28.dp),
            title = { Text(item.title) },
            text = { Text("Купить за ${item.price} коинов? У вас ${me?.coins ?: 0}.") },
            confirmButton = {
                TextButton(onClick = {
                    val m = me; confirm = null
                    if (m != null) scope.launch {
                        container.economy.buy(m, item).onSuccess { message = "Куплено: ${item.title}" }.onFailure { message = it.message ?: "Не удалось купить" }
                    }
                }) { Text("Купить") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Отмена") } }
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String, kind: ShopKind, me: UserProfile?, onBuy: (ShopItem) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope, container: AppContainer, say: (String) -> Unit
) {
    item { Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) }
    items(Shop.items.filter { it.kind == kind }, key = { it.id }) { item ->
        val owned = me != null && item.id in me.owned
        val equipped = me != null && (item.id == me.nickColor || item.id == me.headerAnim)
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                when (item.kind) {
                    ShopKind.NICK -> StyledName(me?.title ?: "Ваше имя", item.id, false, style = MaterialTheme.typography.titleLarge)
                    ShopKind.HEADER -> AnimatedHeader(item.id, Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(16.dp)))
                    ShopKind.PREMIUM -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(me?.title ?: "Ваше имя", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.width(8.dp)); MakerBadge()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text(item.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🪙 ${item.price}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    when {
                        !owned -> Button(onClick = { onBuy(item) }, enabled = me != null && me.coins >= item.price) {
                            Text(if (me != null && me.coins < item.price) "Не хватает ${item.price - me.coins}" else "Купить")
                        }
                        item.kind == ShopKind.PREMIUM -> Text("Куплено ✓", color = MaterialTheme.colorScheme.primary)
                        equipped -> FilledTonalButton(onClick = {
                            scope.launch { if (me != null) container.economy.equip(me, null, item.kind).onFailure { say(it.message ?: "Ошибка") } }
                        }) { Text("Снять") }
                        else -> Button(onClick = {
                            scope.launch { if (me != null) container.economy.equip(me, item, item.kind).onFailure { say(it.message ?: "Ошибка") } }
                        }) { Text("Надеть") }
                    }
                }
            }
        }
    }
}

package com.example.awake.ui.school

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.awake.data.remote.SchoolCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchoolPickerScreen(onBack: () -> Unit, onSchoolSelected: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { SchoolFavoritesStore(context) }
    var favorites by remember { mutableStateOf(store.read()) }
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim()
    val (saved, others) = SchoolCatalog.all.filter {
        it.displayName.contains(search, ignoreCase = true) || it.code.contains(search, ignoreCase = true)
    }.sortedBy { it.initial }.partition { it.code in favorites }
    val list = rememberLazyListState()
    LaunchedEffect(search) { list.scrollToItem(0) }

    Scaffold(topBar = {
        CenterAlignedTopAppBar(
            title = { Text("选择学校") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } }
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("搜索学校") }, placeholder = { Text("输入学校名称或英文简称") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清空搜索") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (saved.isEmpty() && others.isEmpty()) {
                item { Text("未找到匹配的学校，可试试学校全称或英文简称。", modifier = Modifier.padding(vertical = 16.dp)) }
            }
            listOf("已收藏" to saved, "可选学校" to others).forEach { (label, schools) ->
                if (schools.isNotEmpty()) {
                    item(key = label) {
                        Text(label, modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(schools, key = { it.code }) { school ->
                        val favorite = school.code in favorites
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(
                                    Modifier.weight(1f).clickable(role = Role.Button) { onSchoolSelected(school.code) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Text(school.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text("${school.code} · ${school.systemType}", style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { store.toggle(school.code); favorites = store.read() }) {
                                    Icon(if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                                        if (favorite) "取消收藏${school.displayName}" else "收藏${school.displayName}",
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example.cruise_pos.ui.catalog

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cruise.pos.shared.domain.model.MenuCategory

@Composable
fun CatalogSearchBarAndCategoryTabs(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    categories: List<MenuCategory>,
    selectedCategoryId: String?,
    onCategorySelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Quick Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Tìm món, đồ uống...", maxLines = 1) },
            leadingIcon = {
                Icon(imageVector = Icons.Default.Search, contentDescription = "Search")
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = androidx.compose.ui.graphics.Color.White,
                unfocusedContainerColor = androidx.compose.ui.graphics.Color.White,
                focusedBorderColor = androidx.compose.ui.graphics.Color(0xFF0A2342),
                unfocusedBorderColor = androidx.compose.ui.graphics.Color(0xFFE2DDD3)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )

        val sortedCategories = remember(categories) {
            categories.sortedBy { it.displayOrder }
        }

        // Category Filter Carousel / Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isAllSelected = selectedCategoryId == null || selectedCategoryId.equals("ALL", ignoreCase = true)
            val navyColor = androidx.compose.ui.graphics.Color(0xFF0A2342)
            FilterChip(
                selected = isAllSelected,
                onClick = { onCategorySelected(null) },
                label = { Text("🏷️ Tất cả") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = navyColor,
                    selectedLabelColor = androidx.compose.ui.graphics.Color.White
                )
            )

            sortedCategories.forEach { category ->
                val isSelected = category.id.equals(selectedCategoryId, ignoreCase = true)
                val catLower = category.name.lowercase()
                val catIcon = when {
                    "cocktail" in catLower -> "🍸"
                    "burger" in catLower || "grill" in catLower -> "🍔"
                    "massage" in catLower || "spa" in catLower -> "💆"
                    "fragrance" in catLower || "cosmetic" in catLower -> "🛍️"
                    "beer" in catLower || "cider" in catLower -> "🍺"
                    "dessert" in catLower || "ice cream" in catLower -> "🍰"
                    else -> "📁"
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onCategorySelected(category.id) },
                    label = { Text("$catIcon ${category.name}") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = navyColor,
                        selectedLabelColor = androidx.compose.ui.graphics.Color.White
                    )
                )
            }
        }
    }
}

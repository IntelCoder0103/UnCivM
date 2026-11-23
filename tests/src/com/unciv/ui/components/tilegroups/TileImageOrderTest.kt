package com.unciv.ui.components.tilegroups

import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain
import org.junit.Assert.assertEquals
import org.junit.Test

class TileImageOrderTest {
    @Test
    fun edgesGoAfterBaseInRuleVariant() {
        assertEquals(listOf("Tundra", "E1", "E2", "HillT", "ForestT"),
            TileLayerTerrain.insertEdgesAfterBase(listOf("Tundra", "HillT", "ForestT"), listOf("E1", "E2")))
    }

    @Test
    fun singleLayerGetsEdgesAfterIt() {
        assertEquals(listOf("Grassland", "E"), TileLayerTerrain.insertEdgesAfterBase(listOf("Grassland"), listOf("E")))
    }

    @Test
    fun noEdgesKeepsLayers() {
        assertEquals(listOf("A", "B"), TileLayerTerrain.insertEdgesAfterBase(listOf("A", "B"), emptyList()))
    }

    @Test
    fun emptyLayersGetEdgesOnly() {
        assertEquals(listOf("E"), TileLayerTerrain.insertEdgesAfterBase(emptyList(), listOf("E")))
    }
}

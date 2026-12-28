package com.nuvio.tv.livetv.mui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MuiSportsTablesTest {
    @Test fun `an upright table is as wide as a tablet's page and slides on a phone`() {
        assertEquals(784.dp, uprightTableWidth(columns = 6, page = 784.dp)) // was 598: names cut off beside empty room
        assertEquals(598.dp, uprightTableWidth(columns = 6, page = 395.dp))
    }
}

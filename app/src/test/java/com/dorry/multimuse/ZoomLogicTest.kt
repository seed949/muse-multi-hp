package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomLogicTest {
    @Test fun langkahNaikTurun() {
        assertEquals(125, ZoomLogic.next(100))
        assertEquals(150, ZoomLogic.next(125))
        assertEquals(200, ZoomLogic.next(150))
        assertEquals(300, ZoomLogic.next(250))
        assertEquals(300, ZoomLogic.next(300))
        assertEquals(250, ZoomLogic.prev(300))
        assertEquals(100, ZoomLogic.prev(125))
        assertEquals(100, ZoomLogic.prev(100))
    }
    @Test fun nilaiAnehDinormalkan() {
        assertEquals(100, ZoomLogic.normalize(0))
        assertEquals(100, ZoomLogic.normalize(-50))
        assertEquals(150, ZoomLogic.normalize(140))
        assertEquals(300, ZoomLogic.normalize(999))
    }
    @Test fun faktorDanLabel() {
        assertEquals(1.25f, ZoomLogic.factor(100, 125), 0.001f)
        assertEquals(0.5f, ZoomLogic.factor(200, 100), 0.001f)
        assertEquals("150%", ZoomLogic.label(150))
    }
    @Test fun simpanBaca() {
        assertEquals(200, ZoomLogic.parseStored("200"))
        assertEquals(100, ZoomLogic.parseStored(null))
        assertEquals(100, ZoomLogic.parseStored("rusak"))
    }
}

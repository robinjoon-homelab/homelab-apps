package xyz.robinjoon.agentdocs.client

import javax.swing.JRootPane
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacNavigationTest {
    @Test
    fun horizontalSwipesMoveOnlyOneEntry() {
        var position = 1
        fun navigate(direction: HistoryDirection): Boolean {
            position += if (direction == HistoryDirection.BACK) -1 else 1
            return true
        }
        assertTrue(dispatchSwipe("swipedRight", ::navigate))
        assertEquals(0, position)
        assertTrue(dispatchSwipe("swipedLeft", ::navigate))
        assertEquals(1, position)
    }

    @Test
    fun blockedSwipesAndOtherGesturesRemainUnconsumed() {
        assertFalse(dispatchSwipe("swipedLeft") { false })
        assertFalse(dispatchSwipe("swipedRight") { false })
        for (name in listOf("swipedUp", "swipedDown", "scroll", "magnify")) {
            assertFalse(dispatchSwipe(name) { error("가로 스와이프가 아닙니다.") })
        }
    }

    @Test
    fun macJdkRegistersAndRemovesRootPaneListener() {
        org.junit.Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"))
        SwingUtilities.invokeAndWait {
            val root = JRootPane()
            repeat(2) {
                assertNotNull(installSwipe(root) { error("등록 중 탐색이 실행됐습니다.") }).close()
            }
        }
    }
}

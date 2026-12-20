package xyz.robinjoon.agentdocs.client

import java.lang.reflect.Proxy
import javax.swing.JComponent

internal enum class HistoryDirection { BACK, FORWARD }

// Apple 전용 API가 없는 JVM에서도 데스크톱 모듈은 로드되어야 한다.
internal fun installSwipe(root: JComponent, navigate: (HistoryDirection) -> Boolean): AutoCloseable? {
    try {
        val utilities = Class.forName("com.apple.eawt.event.GestureUtilities")
        val listener = Class.forName("com.apple.eawt.event.GestureListener")
        val swipe = Class.forName("com.apple.eawt.event.SwipeListener")
        val consume = Class.forName("com.apple.eawt.event.GestureEvent").getMethod("consume")
        val add = utilities.getMethod("addGestureListenerTo", JComponent::class.java, listener)
        val remove = utilities.getMethod("removeGestureListenerFrom", JComponent::class.java, listener)
        val handler = Proxy.newProxyInstance(swipe.classLoader, arrayOf(swipe)) { self, method, args ->
            when (method.name) {
                "equals" -> self === args?.first()
                "hashCode" -> System.identityHashCode(self)
                "toString" -> "Agent Docs swipe"
                else -> {
                    if (dispatchSwipe(method.name, navigate)) consume.invoke(args!!.first())
                    null
                }
            }
        }
        add.invoke(null, root, handler)
        return AutoCloseable { remove.invoke(null, root, handler) }
    } catch (_: ReflectiveOperationException) {
        return null
    }
}

// AWT는 NSEvent의 양수 deltaX(이전 페이지)를 swipedRight로 보낸다.
internal fun dispatchSwipe(name: String, navigate: (HistoryDirection) -> Boolean): Boolean = when (name) {
    "swipedRight" -> navigate(HistoryDirection.BACK)
    "swipedLeft" -> navigate(HistoryDirection.FORWARD)
    else -> false
}

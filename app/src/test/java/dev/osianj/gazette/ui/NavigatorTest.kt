package dev.osianj.gazette.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NavigatorTest {
    @Test fun routesRoundTrip() {
        val routes = listOf(Route.Edition, Route.Settings, Route.Pages, Route.Page(42), Route.Archive, Route.ArchivedEdition(7))
        assertEquals(routes, routes.map { Route.decode(it.encode()) })
    }

    @Test fun stackRestoresAndNeverEmpties() {
        val nav = Navigator(listOf(Route.Edition))
        nav.push(Route.Settings)
        nav.push(Route.Page(3))
        val restored = Navigator(nav.encode().map(Route::decode))
        assertEquals(Route.Page(3), restored.current)
        restored.pop(); restored.pop(); restored.pop()
        assertEquals(Route.Edition, restored.current)
        assertFalse(restored.canGoBack)
    }
}

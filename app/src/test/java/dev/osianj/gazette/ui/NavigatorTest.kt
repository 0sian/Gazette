package dev.osianj.gazette.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun resetGoesBackToThePaper() {
        val nav = Navigator(listOf(Route.Edition, Route.Archive, Route.ArchivedEdition(3)))
        nav.reset()
        assertEquals(listOf("edition"), nav.encode())
        assertFalse(nav.canGoBack)
    }

    @Test fun aNewEditionWhileAwayOpensThePaper() {
        // Yesterday: the paper was edition 3, then the app went into the background.
        val back = NewEditionReturn()
        assertFalse("first sight of a paper is no reason to move", back.onResume(3))
        // Overnight the app is killed; Android restores it, and edition 4 has been printed.
        val restored = NewEditionReturn(back.seen)
        assertFalse("not known yet: the database is still loading", restored.onResume(null))
        assertTrue(restored.onLatest(4))
        // The same paper on later visits leaves you where you are.
        assertFalse(restored.onResume(4))
    }

    @Test fun aNewEditionWhileTheAppIsOpenWaitsForTheNextVisit() {
        val back = NewEditionReturn()
        back.onResume(3)
        assertFalse("never moves you mid-use", back.onLatest(4))
        assertTrue(back.onResume(4))
    }
}

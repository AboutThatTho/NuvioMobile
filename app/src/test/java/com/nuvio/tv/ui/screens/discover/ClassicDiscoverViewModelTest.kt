package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.DiscoverSettings
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClassicDiscoverViewModelTest {
    @Before fun before() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun after() = Dispatchers.resetMain()

    private fun catalog(id: String, type: ContentType = ContentType.MOVIE, vararg extra: CatalogExtra) =
        CatalogDescriptor(type = type, id = id, name = id, extra = extra.toList())

    private fun addon(vararg catalogs: CatalogDescriptor) = Addon(
        id = "a", name = "Cinemeta", version = "1", description = null, logo = null, baseUrl = "https://a",
        catalogs = catalogs.toList(), types = emptyList(), resources = emptyList()
    )

    private fun title(id: String, year: String? = null) = MetaPreview(
        id = id, type = ContentType.MOVIE, name = id, poster = null, posterShape = PosterShape.POSTER, background = null,
        logo = null, description = null, releaseInfo = year, imdbRating = null, genres = emptyList()
    )

    private val skip = CatalogExtra("skip")
    private val genre = CatalogExtra("genre", options = listOf("Action", "Drama"))
    private val addons = MutableStateFlow(listOf(
        addon(
            catalog("Popular", ContentType.MOVIE, skip, genre), catalog("New", ContentType.MOVIE, skip), catalog("Shows", ContentType.SERIES),
            catalog("Find", ContentType.MOVIE, CatalogExtra("search", isRequired = true)),
            catalog("By Genre", ContentType.MOVIE, genre.copy(isRequired = true)),
            catalog("Odd", ContentType.MOVIE, CatalogExtra("calendarVideosIds", isRequired = true))
        )
    ))
    private val asked = mutableListOf<String>()
    private var answer: (catalog: String, genre: String?, skip: Int) -> List<MetaPreview>? = { id, _, at -> listOf(title("$id$at"), title("${id}b$at")) }
    private var settings = DiscoverSettings()
    private var hideUnreleased = false

    private fun model(): ClassicDiscoverViewModel {
        val repository = mockk<CatalogRepository>()
        every { repository.getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            val id = arg<String>(3)
            val at = arg<Int>(6)
            val genre = arg<Map<String, String>>(8)["genre"]
            asked += "$id $genre $at"
            val items = answer(id, genre, at)
            val result: NetworkResult<CatalogRow> = if (items == null) NetworkResult.Error("no") else NetworkResult.Success(
                CatalogRow("a", "Cinemeta", "https://a", id, id, ContentType.MOVIE, items = items, hasMore = at < 200, currentPage = at / 100, supportsSkip = true, nextSkip = at + 100)
            )
            flowOf(NetworkResult.Loading, result) as Flow<NetworkResult<CatalogRow>>
        }
        val store = mockk<DiscoverStore> {
            coEvery { current() } answers { DiscoverProfile(settings = settings) }
            coEvery { update(any<(DiscoverSettings) -> DiscoverSettings>()) } answers { settings = firstArg<(DiscoverSettings) -> DiscoverSettings>()(settings) }
        }
        val layout = mockk<LayoutPreferenceDataStore>(relaxed = true) { every { hideUnreleasedContent } answers { flowOf(this@ClassicDiscoverViewModelTest.hideUnreleased) } }
        return ClassicDiscoverViewModel(
            mockk<AddonRepository> { every { getInstalledAddons() } returns addons },
            mockk<ServerCatalog> { every { searchAddons } returns flowOf(emptyList()) },
            repository, store, layout, mockk(relaxed = true), mockk(relaxed = true)
        )
    }

    private fun ClassicDiscoverViewModel.ids() = state.value.items.map { it.id }

    @Test
    fun `it lists what can be browsed and opens the first catalog`() {
        val m = model()
        assertEquals(listOf("Popular", "New", "Shows", "By Genre"), m.state.value.catalogs.map { it.name })
        assertEquals("Popular", m.state.value.catalog?.name)
        assertEquals(listOf("Popular0", "Popularb0"), m.ids())
    }

    @Test
    fun `type, catalog and genre each open what they name, and the catalog is remembered`() {
        val m = model()
        m.chooseType("series")
        assertEquals("Shows", m.state.value.catalog?.name)
        m.chooseCatalog(m.state.value.catalogs.first { it.name == "Popular" }.key)
        m.chooseGenre("Drama")
        assertEquals("Popular Drama 0", asked.last())
        m.chooseGenre(null)
        assertEquals("Popular null 0", asked.last())
        m.chooseCatalog(m.state.value.catalogs.first { it.name == "New" }.key)
        assertEquals("New", model().state.value.catalog?.name)
    }

    @Test
    fun `a catalog that needs a genre starts on its first`() {
        val m = model()
        m.chooseCatalog(m.state.value.catalogs.first { it.name == "By Genre" }.key)
        assertEquals("Action", m.state.value.genre)
        assertEquals("By Genre Action 0", asked.last())
    }

    @Test
    fun `more titles are added below until there are none`() {
        val m = model()
        m.loadMore()
        assertEquals(listOf("Popular0", "Popularb0", "Popular100", "Popularb100"), m.ids())
        m.loadMore()
        assertFalse(m.state.value.hasMore)
        val requests = asked.size
        m.loadMore()
        assertEquals(requests, asked.size)
    }

    @Test
    fun `a page with only titles that aren't out yet is stepped over`() {
        hideUnreleased = true
        answer = { id, _, at -> if (at == 0) listOf(title("$id$at", "2099")) else listOf(title("$id$at", "2001")) }
        assertEquals(listOf("Popular100"), model().ids())
    }

    @Test
    fun `an add-on that doesn't answer can be tried again`() {
        val good = answer
        answer = { _, _, _ -> null }
        val m = model()
        assertTrue(m.state.value.failed)
        answer = good
        m.retry()
        assertFalse(m.state.value.failed)
        assertEquals(2, m.ids().size)
    }

    @Test
    fun `add-ons that come in late don't move a choice made here`() {
        val m = model()
        m.chooseCatalog(m.state.value.catalogs.first { it.name == "New" }.key)
        val requests = asked.size
        addons.value = addons.value + addon(catalog("Late")).copy(id = "b", baseUrl = "https://b")
        assertEquals("New", m.state.value.catalog?.name)
        assertEquals(5, m.state.value.catalogs.size)
        assertEquals(requests, asked.size)
    }
}

package com.combo.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.click
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeLeft
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.rightClick
import com.combo.ImageFixtures
import com.combo.core.image.ImagePicker
import com.combo.core.image.PngDestination
import com.combo.core.image.PngOutput
import com.combo.core.platform.IdGenerator
import com.combo.core.platform.WallClock
import com.combo.data.ComboWithItems
import com.combo.data.PhotoEntity
import com.combo.di.viewModelModule
import com.combo.domain.BitmapSource
import com.combo.domain.CatalogItemRef
import com.combo.domain.CatalogRepository
import com.combo.domain.ComboPngExporter
import com.combo.domain.ComboRepository
import com.combo.domain.PhotoRepository
import com.combo.domain.image.ThumbnailSource
import com.combo.feature.builder.EDITOR_CANVAS_TAG
import com.combo.feature.library.LIB_CREATE_COMBO_TAG
import com.combo.feature.library.LIB_SELECT_TAG
import com.combo.feature.library.PHOTO_CELL_TAG_PREFIX
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.koin.compose.KoinIsolatedContext
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.combo.data.createAppDb
import com.combo.domain.ComboRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * Переходы через настоящий [AppNav]: ViewModel'и записей создаёт Koin из [viewModelModule],
 * а аргументы перехода доезжают параметром фабрики. Связку «запись навигации + фабрика»
 * проверяем на живом стеке: сбой в ней виден только при реальном создании ViewModel.
 */
@OptIn(ExperimentalTestApi::class)
class AppNavViewModelTest : UiTestBase() {

    @get:Rule
    val tempDir = TemporaryFolder()

    /** Прикладной Koin с фейковым слоем данных: фабрики ViewModel — боевые. */
    private fun appKoin(
        photoRepo: PhotoRepository,
        comboRepo: ComboRepository = FakeComboRepository(),
        bitmapSource: BitmapSource = StubBitmapSource(),
        settings: FakeGallerySettingsRepository = FakeGallerySettingsRepository(),
        catalogs: CatalogRepository? = null,
        thumbnails: ThumbnailSource = EmptyThumbnailSource,
    ): KoinApplication = trackKoin(
        koinApplication {
            modules(
                viewModelModule,
                module { single<com.combo.domain.GallerySettingsRepository> { settings } },
                module {
                    single<PhotoRepository> { photoRepo }
                    single<ComboRepository> { comboRepo }
                    single<BitmapSource> { bitmapSource }
                    single {
                        val output = object : PngOutput {
                            override suspend fun chooseDestination(name: String): PngDestination? = null
                            override suspend fun write(destination: PngDestination, image: ImageBitmap) =
                                error("The test picker never returns a destination")
                        }
                        ComboPngExporter(comboRepo, photoRepo, bitmapSource, output, ioDispatcher)
                    }
                    single<ImagePicker> { FakeImagePicker() }
                    single<ThumbnailSource> { thumbnails }
                    if (catalogs != null) single { catalogs }
                    single<IdGenerator> {
                        var nextId = 0
                        IdGenerator { "gen-${nextId++}" }
                    }
                    single<WallClock> { WallClock { 1_000L } }
                    single<CoroutineDispatcher> { ioDispatcher }
                },
            )
        },
    )

    private fun ComposeUiTest.setAppNavContent(koin: KoinApplication) {
        setContent {
            KoinIsolatedContext(koin) { AppNav(backDispatcher) }
        }
    }

    @Test
    fun removingAppNavCancelsTheRootViewModelCollectors() = runComposeUiTest {
        val delegate = FakePhotoRepository()
        val collecting = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        val repo = object : PhotoRepository by delegate {
            override fun all() = flow<List<PhotoEntity>> {
                collecting.set(true)
                try {
                    emit(emptyList())
                    awaitCancellation()
                } finally {
                    cancelled.set(true)
                }
            }
        }
        val koin = appKoin(repo)
        val present = mutableStateOf(true)
        setContent {
            KoinIsolatedContext(koin) {
                if (present.value) AppNav(backDispatcher)
            }
        }
        waitUntil { collecting.get() }

        runOnIdle { present.value = false }
        waitUntil { cancelled.get() }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun clickingPhotoWithLibraryAlreadyLoadedOpensItsPage() = runComposeUiTest {
        // Оконный Main ставит задачи в очередь, как desktop-приложение.
        Dispatchers.setMain(Dispatchers.Swing)
        val photos = (1..6).map { photoEntity("p$it", "photo-$it.jpg") }
        val requested = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val source = object : BitmapSource {
            override suspend fun get(photoId: String, requiredPx: Int) =
                StubBitmapSource().get(photoId, requiredPx).also { requested.add(photoId) }
        }
        setAppNavContent(appKoin(FakePhotoRepository(photos), bitmapSource = source))
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag(PHOTO_CELL_TAG_PREFIX + "p5").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithTag(PHOTO_CELL_TAG_PREFIX + "p5").performClick()
        waitForIdle()

        onNodeWithText("5 / 6").assertIsDisplayed()
        onNodeWithText("photo-5.jpg").assertDoesNotExist()
        assertTrue("выбранное фото загружено", requested.contains("p5"))
        assertFalse("просмотр не должен начинать загрузку с нулевой страницы", requested.contains("p1"))
    }

    @Test
    fun createComboFromSelectionOpensBuilder() = runComposeUiTest {
        val photoRepo = FakePhotoRepository(listOf(photoEntity("p1"), photoEntity("p2")))
        setAppNavContent(appKoin(photoRepo))
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag(PHOTO_CELL_TAG_PREFIX + "p1").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithTag(LIB_SELECT_TAG).performClick()
        waitForIdle()
        onAllNodesWithTag(PHOTO_CELL_TAG_PREFIX + "p1")[0].performClick()
        onAllNodesWithTag(PHOTO_CELL_TAG_PREFIX + "p2")[0].performClick()
        waitForIdle()
        onNodeWithText("Selected: 2").assertExists()

        onNodeWithTag(LIB_CREATE_COMBO_TAG).performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag(EDITOR_CANVAS_TAG).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun editFromComboListOpensBuilder() = runComposeUiTest {
        val comboRepo = FakeComboRepository(
            listOf(ComboWithItems(combo = comboEntity("c1", "Trip"), items = emptyList())),
        )
        setAppNavContent(appKoin(FakePhotoRepository(), comboRepo))

        onNodeWithText("Combos").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag("combo_card_c1").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "список комбо не предлагает неподдерживаемое действие Play",
            onAllNodesWithContentDescription("Play").fetchSemanticsNodes().isEmpty(),
        )

        onNodeWithContentDescription("Edit").performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag(EDITOR_CANVAS_TAG).fetchSemanticsNodes().isNotEmpty()
        }
    }
    @Test
    fun previewMouseButtonsOpenViewerAndEditor() = runComposeUiTest {
        val photos = listOf(photoEntity("p1"), photoEntity("p2"))
        val combos = listOf(
            ComboWithItems(comboEntity("c1", "Trip"), listOf(comboItemEntity("i1", "c1", 0, photoId = "p1"))),
            ComboWithItems(comboEntity("c2", "Weekend"), listOf(comboItemEntity("i2", "c2", 0, photoId = "p2"))),
        )
        val source = object : BitmapSource {
            override suspend fun get(photoId: String, requiredPx: Int) = ImageFixtures.patternBitmap()
        }
        setAppNavContent(appKoin(FakePhotoRepository(photos), FakeComboRepository(combos), bitmapSource = source))
        onNodeWithText("Combos").performClick()
        onNodeWithTag("combo_preview_c2").performMouseInput { click() }
        onNodeWithText("Weekend").assertIsDisplayed()
        val viewer = onNodeWithTag("combo_viewer")
        val fitted = viewer.captureToImage()
        capturePreview("combo-viewer", fitted)

        viewer.performTouchInput { swipeRight() }
        onNodeWithText("Trip").assertIsDisplayed()
        viewer.performKeyInput { pressKey(Key.DirectionRight) }
        onNodeWithText("Weekend").assertIsDisplayed()

        viewer.performTouchInput {
            pinch(
                start0 = center - Offset(40f, 0f),
                end0 = center - Offset(125f, 0f),
                start1 = center + Offset(40f, 0f),
                end1 = center + Offset(125f, 0f),
            )
        }
        val zoomed = viewer.captureToImage()
        val sampleX = fitted.width / 2
        val sampleY = fitted.height / 10
        assertTrue(fitted.toPixelMap()[sampleX, sampleY] != zoomed.toPixelMap()[sampleX, sampleY])
        capturePreview("combo-viewer-zoomed", zoomed)

        pressEsc()
        val preview = onNodeWithTag("combo_preview_c2").assertIsDisplayed()
        preview.performMouseInput {
            moveTo(center)
            press(MouseButton.Secondary)
            moveTo(topCenter - Offset(0f, 30f))
            release(MouseButton.Secondary)
        }
        preview.assertIsDisplayed()
        preview.performMouseInput { click(button = MouseButton.Secondary) }
        onNodeWithTag(EDITOR_CANVAS_TAG).assertIsDisplayed()
        onNodeWithTag("builder_combo_name").assertTextEquals("Weekend")
        pressEsc()
        preview.assertIsDisplayed()
    }

    private fun capturePreview(name: String, image: ImageBitmap) {
        File("build/ui-previews", "$name.png").apply {
            parentFile.mkdirs()
            writeBytes(ImageFixtures.pngBytes(image))
        }
    }

    @Test
    fun catalogUsesSharedViewersWithOnlyItsPhotosAndCombosInGalleryOrder() {
        val db = createAppDb(tempDir.newFile("catalog-viewer.db"))
        try {
            val photos = listOf(
                photoEntity("outside").copy(importedAt = 30L),
                photoEntity("new").copy(importedAt = 20L),
                photoEntity("old").copy(importedAt = 10L),
            )
            val comboRepo = ComboRepositoryImpl(db, db.combos())
            val catalogs = CatalogRepository(db, IdGenerator { "trip" })
            runBlocking {
                for (photo in photos) db.photos().insert(photo)
                comboRepo.saveCombo(
                    comboEntity("c1", "Earlier combo").copy(updatedAt = 10L),
                    listOf(comboItemEntity("i1", "c1", 0, photoId = "old")),
                )
                comboRepo.saveCombo(
                    comboEntity("c2", "Later combo").copy(updatedAt = 20L),
                    listOf(comboItemEntity("i2", "c2", 0, photoId = "new")),
                )
                comboRepo.saveCombo(
                    comboEntity("outside-combo", "Outside combo").copy(updatedAt = 30L),
                    listOf(comboItemEntity("i3", "outside-combo", 0, photoId = "outside")),
                )
                catalogs.create("Trips", setOf(
                    CatalogItemRef.Photo("old"), CatalogItemRef.Photo("new"),
                    CatalogItemRef.Combo("c1"), CatalogItemRef.Combo("c2"),
                ))
            }
            runSkikoComposeUiTest(Size(1000f, 720f)) {
                val bitmap = ImageFixtures.halvesBitmap(240, 160)
                val settings = FakeGallerySettingsRepository()
                setAppNavContent(appKoin(
                    FakePhotoRepository(photos), comboRepo, settings = settings, catalogs = catalogs,
                    thumbnails = ThumbnailSource { bitmap },
                ))
                onNodeWithText("Catalogs").performMouseInput { click() }
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_card_trip").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithTag("catalog_card_trip").assertHeightIsEqualTo(102.dp)
                capturePreview("catalogs-filmstrip", onNodeWithTag("catalogs_screen").captureToImage())
                val slider = onNodeWithTag("gallery_size_slider")
                slider.performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
                onNodeWithTag("catalog_card_trip").assertHeightIsEqualTo(153.dp)
                assertEquals(com.combo.data.GallerySettings(catalogsPercent = 150f), settings.settings)
                onNodeWithTag("catalog_card_trip").performMouseInput { click() }
                onNodeWithText("150%").assertIsDisplayed()
                val catalogPhoto = onNodeWithTag("catalog_preview_photo:old")
                val enlarged = catalogPhoto.getUnclippedBoundsInRoot()
                onNodeWithTag("gallery_size_reset").performMouseInput { click() }
                onNodeWithText("100%").assertIsDisplayed()
                val normal = catalogPhoto.getUnclippedBoundsInRoot()
                assertTrue(normal.right - normal.left < enlarged.right - enlarged.left)
                assertEquals(com.combo.data.GallerySettings(), settings.settings)
                catalogPhoto.performMouseInput { click() }
                onNodeWithText("2 / 2").assertIsDisplayed()
                val photoViewer = onNodeWithTag("photo_viewer")
                photoViewer.performTouchInput { swipeRight() }
                onNodeWithText("1 / 2").assertIsDisplayed()
                photoViewer.performKeyInput { pressKey(Key.DirectionLeft) }
                onNodeWithText("1 / 2").assertIsDisplayed()
                photoViewer.performKeyInput { pressKey(Key.DirectionRight) }
                onNodeWithText("2 / 2").assertIsDisplayed()
                pressEsc()

                onNodeWithTag("catalog_preview_combo:c1").performMouseInput { click() }
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Earlier combo").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Earlier combo").assertIsDisplayed()
                val comboViewer = onNodeWithTag("combo_viewer")
                comboViewer.performKeyInput { pressKey(Key.DirectionLeft) }
                onNodeWithText("Later combo").assertIsDisplayed()
                comboViewer.performKeyInput { pressKey(Key.DirectionLeft) }
                onNodeWithText("Later combo").assertIsDisplayed()
                onNodeWithText("Outside combo").assertDoesNotExist()
                comboViewer.performTouchInput { swipeLeft() }
                onNodeWithText("Earlier combo").assertIsDisplayed()
                pressEsc()
                onNodeWithTag("catalog_contents").assertIsDisplayed()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun mixedCatalogsCanBeManagedFromTheOverviewAndTheLibrary() {
        val db = createAppDb(tempDir.newFile("catalogs.db"))
        try {
            val photos = listOf(photoEntity("p1", "Forest.jpg"), photoEntity("p2", "Lake.jpg"))
            val comboRepo = ComboRepositoryImpl(db, db.combos())
            var nextId = 0
            val catalogs = CatalogRepository(db, IdGenerator { "catalog-${++nextId}" })
            runBlocking {
                for (photo in photos) db.photos().insert(photo)
                comboRepo.saveCombo(comboEntity("c1", "Weekend"), listOf(comboItemEntity("i1", "c1", 0, photoId = "p1")))
                catalogs.create("Shortlist", setOf(CatalogItemRef.Photo("p1"), CatalogItemRef.Combo("c1")))
                catalogs.create("To sort")
            }
            runSkikoComposeUiTest(Size(1000f, 720f)) {
                val bitmap = ImageFixtures.halvesBitmap(240, 160)
                setAppNavContent(appKoin(FakePhotoRepository(photos), comboRepo, catalogs = catalogs, thumbnails = ThumbnailSource { bitmap }))
                onNodeWithText("Catalogs").performMouseInput { click() }
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_card_catalog-1").fetchSemanticsNodes().isNotEmpty() }
                capturePreview("catalogs-overview", onNodeWithTag("catalogs_screen").captureToImage())
                onNodeWithText("New catalog").performClick()
                onNodeWithContentDescription("Name").performTextReplacement("Trips")
                onNodeWithText("Create catalog").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("This catalog is empty").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Add items").performClick()
                capturePreview("catalogs-picker", onNodeWithTag("catalog_picker_grid").captureToImage())
                onNodeWithTag("catalog_pick_photo:p1").performClick()
                onNodeWithText("Forest.jpg").assertDoesNotExist()
                onNodeWithContentDescription("Forest.jpg").assertDoesNotExist()
                onNode(hasText("Combos") and hasAnyAncestor(isDialog())).performClick()
                onNodeWithTag("catalog_pick_combo:c1").performClick()
                onNodeWithText("Weekend").assertDoesNotExist()
                onNodeWithText("2 selected").assertIsDisplayed()
                onNode(hasText("Add items") and hasAnyAncestor(isDialog())).performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("1 photo · 1 combo").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Forest.jpg").assertDoesNotExist()
                onNodeWithText("Weekend").assertDoesNotExist()
                onNodeWithTag("catalog_preview_photo:p1").assertIsDisplayed()
                onNodeWithTag("catalog_preview_combo:c1").assertIsDisplayed()
                capturePreview("catalogs-mixed", onNodeWithTag("catalogs_screen").captureToImage())
                onNodeWithText("Add items").performClick()
                onNodeWithTag("catalog_pick_photo:p1").assertIsNotEnabled()
                onNodeWithText("Cancel").performClick()
                onNodeWithTag("catalog_actions_photo:p1").performMouseInput { click() }
                onNodeWithText("Delete original…").performClick()
                onNodeWithText("This photo is used in a combo").assertIsDisplayed()
                onNodeWithText("Forest.jpg", substring = true).assertDoesNotExist()
                onNodeWithText("Close").performClick()
                onNodeWithTag("catalog_actions_photo:p1").performMouseInput { click() }
                onNodeWithText("Remove from this catalog").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("0 photos · 1 combo").fetchSemanticsNodes().isNotEmpty() }
                pressEsc()
                onNodeWithTag("catalog_card_catalog-1").performClick()
                onNodeWithTag("catalog_preview_photo:p1").assertIsDisplayed()
                onNodeWithTag("catalog_actions_combo:c1").performMouseInput { click() }
                onNodeWithText("Delete original…").performClick()
                onNodeWithText("This combo will be permanently deleted. Its links in 2 catalogs will also be removed.").assertIsDisplayed()
                onNodeWithText("Delete original").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("1 photo · 0 combos").fetchSemanticsNodes().isNotEmpty() }
                pressEsc()
                onNodeWithText("Photos").performClick()
                onNodeWithTag(PHOTO_CELL_TAG_PREFIX + "p2").performMouseInput { rightClick() }
                onNodeWithTag(PHOTO_CELL_TAG_PREFIX + "p1").performClick()
                onNodeWithText("Selected: 2").assertIsDisplayed()
                onNodeWithText("Add to catalogs…").performClick()
                onNodeWithText("Cancel").performClick()
                onNodeWithText("Selected: 2").assertIsDisplayed()
                onNodeWithText("Add to catalogs…").performClick()
                onNodeWithText("Trips").performClick()
                onNodeWithText("Add links").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_overview").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Photos").performClick()
                onNodeWithTag(LIB_SELECT_TAG).assertIsDisplayed()

                onNodeWithTag(PHOTO_CELL_TAG_PREFIX + "p2").performMouseInput { rightClick() }
                onNodeWithText("Add to catalogs…").performClick()
                onNodeWithText("New catalog…").performClick()
                onNodeWithContentDescription("Name").performTextReplacement("Lake")
                onNodeWithText("Create catalog").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_card_catalog-4").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Photos").performClick()
                onNodeWithTag(LIB_SELECT_TAG).assertIsDisplayed()
            }
            runBlocking {
                assertEquals(null, comboRepo.get("c1"))
                assertEquals(photos.map { CatalogItemRef.Photo(it.id) }.toSet(), catalogs.all().first().single { it.name == "Trips" }.items)
                assertEquals(setOf(CatalogItemRef.Photo("p2")), catalogs.all().first().single { it.name == "Lake" }.items)
                assertEquals(setOf(CatalogItemRef.Photo("p1")), catalogs.all().first().single { it.name == "Shortlist" }.items)
            }
            runSkikoComposeUiTest(Size(630f, 1050f), density = Density(1.5f, 1.25f)) {
                setAppNavContent(appKoin(FakePhotoRepository(photos), comboRepo, catalogs = catalogs))
                onNodeWithText("Catalogs").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_card_catalog-1").fetchSemanticsNodes().isNotEmpty() }
                capturePreview("catalogs-narrow", onNodeWithTag("catalogs_screen").captureToImage())
                onNodeWithTag("catalog_card_catalog-1").performClick()
                onNodeWithContentDescription("Catalog actions").performMouseInput { click() }
                onNodeWithText("Rename catalog…").performClick()
                onNodeWithContentDescription("Name").performTextReplacement("For print")
                onNodeWithText("Save name").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("For print").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithContentDescription("Catalog actions").performMouseInput { click() }
                onNodeWithText("Delete catalog…").performClick()
                onNodeWithText("Delete catalog").performClick()
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("catalog_overview").fetchSemanticsNodes().isNotEmpty() }
            }
            runBlocking {
                assertEquals(listOf("Lake", "To sort", "Trips"), catalogs.all().first().map { it.name })
                assertTrue(db.photos().get("p1") != null)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun galleryScaleSurvivesTabsViewerAndBuilderIndependently() = runComposeUiTest {
        val settings = FakeGallerySettingsRepository()
        setAppNavContent(appKoin(FakePhotoRepository(listOf(photoEntity("p1"))), settings = settings))
        waitUntil { onAllNodesWithTag(PHOTO_CELL_TAG_PREFIX + "p1").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("gallery_size_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        onNodeWithTag(PHOTO_CELL_TAG_PREFIX + "p1").performClick()
        waitForIdle()
        pressEsc()
        onNodeWithText("150%").assertIsDisplayed()
        onNodeWithText("Combos").performClick()
        onNodeWithText("100%").assertIsDisplayed()
        onNodeWithTag("gallery_size_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(75f) }
        onNodeWithTag("combo_list_new_combo").performClick()
        waitForIdle()
        pressEsc()
        onNodeWithTag("builder_exit_discard").performClick()
        onNodeWithText("75%").assertIsDisplayed()
        onNodeWithText("Photos").performClick()
        onNodeWithText("150%").assertIsDisplayed()
        assertEquals(com.combo.data.GallerySettings(150f, 75f), settings.settings)
    }

    @Test
    fun savingEditedComboAsNewRetainsOriginalAndCreatesIndependentFrames() {
        val db = createAppDb(tempDir.newFile("combos.db"))
        try {
            val photos = listOf(photoEntity("p1"), photoEntity("p2"))
            val initial = ComboWithItems(
                comboEntity("c1", "Trip").copy(createdAt = 100L),
                listOf(
                    comboItemEntity("i1", "c1", 0, photoId = "p1"),
                    comboItemEntity("i2", "c1", 1, photoId = "p2"),
                ),
            )
            val repo = ComboRepositoryImpl(db, db.combos())
            runBlocking {
                for (photo in photos) db.photos().insert(photo)
                repo.saveCombo(initial.combo, initial.items)
            }

            runSkikoComposeUiTest(Size(630f, 1050f), density = Density(1.5f, 1.25f)) {
                setAppNavContent(appKoin(FakePhotoRepository(photos), repo))
                onNodeWithText("Combos").performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("combo_edit_c1").fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithTag("combo_edit_c1").performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(EDITOR_CANVAS_TAG).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithTag("builder_combo_name").performTextReplacement("Trip variation")
                onNodeWithText("Save as new").performClick()

                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("combo_preview_gen-0").fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithTag("combo_preview_c1").assertIsDisplayed()
            }

            runBlocking {
                val (combo, frames) = checkNotNull(repo.get("gen-0"))
                assertEquals("Trip variation", combo.name)
                assertEquals(1_000L, combo.createdAt)
                assertEquals(combo.createdAt, combo.updatedAt)
                assertEquals(listOf("p1", "p2"), frames.map { it.photoId })
                assertEquals(listOf(0, 1), frames.map { it.zIndex })
                assertEquals(setOf("gen-1", "gen-2"), frames.map { it.id }.toSet())
                assertTrue(frames.all { it.comboId == combo.id })
                assertEquals(initial, repo.get("c1"))
            }
        } finally {
            db.close()
        }
    }
}

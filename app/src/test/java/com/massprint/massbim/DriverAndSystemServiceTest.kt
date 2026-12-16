package com.massprint.massbim

import android.content.Context
import android.print.PageRange
import android.print.PrintAttributes
import androidx.test.core.app.ApplicationProvider
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintQuality
import com.massprint.massbim.printer.driver.DriverHttpFetcher
import com.massprint.massbim.printer.driver.DriverMatchCriteria
import com.massprint.massbim.printer.driver.DriverProfileRepository
import com.massprint.massbim.printer.driver.DriverProfileSource
import com.massprint.massbim.printer.driver.DriverResolveOutcome
import com.massprint.massbim.printer.model.DiscoveredPrinter
import com.massprint.massbim.printer.model.PrinterProtocolFamily
import com.massprint.massbim.printer.model.PrinterTransport
import com.massprint.massbim.printer.service.MassPrintSystemService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriverAndSystemServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun offlineCacheHitSkipsNetworkAndVerifiesDigest() = runTest {
        val rootDir = tempFolder.newFolder("app_files")
        val driversDir = File(rootDir, DriverProfileRepository.DRIVERS_FOLDER_NAME).apply { mkdirs() }
        val profileBytes = SAMPLE_EPSON_L350_JSON.toByteArray(Charsets.UTF_8)
        val sha = DriverProfileRepository.sha256Hex(profileBytes)

        File(driversDir, "epson_l350.json").writeBytes(profileBytes)
        File(driversDir, DriverProfileRepository.INDEX_CACHE_FILE_NAME).writeText(
            sampleIndexJson(epsonSha = sha),
            Charsets.UTF_8,
        )

        var networkCalls = 0
        val failingIfCalledFetcher = DriverHttpFetcher { _, _ ->
            networkCalls++
            throw AssertionError("Network fetcher must not be called when valid offline cache exists")
        }

        val repo = DriverProfileRepository(filesDir = rootDir, httpFetcher = failingIfCalledFetcher)
        val outcome = repo.resolveProfileForPrinter(sampleUsbPrinter(vid = 1208, pid = 2201))

        assertEquals(0, networkCalls)
        assertTrue(outcome is DriverResolveOutcome.FromOfflineCache)
        assertEquals(DriverMatchCriteria.VID_PID, outcome.matchCriteria)
        assertEquals("epson_l350", outcome.profile.id)
        assertEquals(DriverProfileSource.LOCAL_CACHE, outcome.profile.source)
    }

    @Test
    fun cdnDownloadMatchesVidPidMfgMdlCmdAndSavesAtomically() = runTest {
        val rootDir = tempFolder.newFolder("app_files_cdn")
        val epsonBytes = SAMPLE_EPSON_L350_JSON.toByteArray(Charsets.UTF_8)
        val canonBytes = SAMPLE_CANON_JSON.toByteArray(Charsets.UTF_8)
        val hpBytes = SAMPLE_HP_JSON.toByteArray(Charsets.UTF_8)

        val indexBytes = sampleIndexJson(
            epsonSha = DriverProfileRepository.sha256Hex(epsonBytes),
            canonSha = DriverProfileRepository.sha256Hex(canonBytes),
            hpSha = DriverProfileRepository.sha256Hex(hpBytes),
        ).toByteArray(Charsets.UTF_8)

        val fetcher = DriverHttpFetcher { url, _ ->
            when {
                url.endsWith("drivers-index.json") -> indexBytes
                url.endsWith("epson_l350.json") -> epsonBytes
                url.endsWith("canon_ip2770.json") -> canonBytes
                url.endsWith("hp_pcl_generic.json") -> hpBytes
                else -> throw IOException("Not found: $url")
            }
        }

        val repo = DriverProfileRepository(filesDir = rootDir, httpFetcher = fetcher)

        // 1) Exact VID:PID match
        val vidPidOutcome = repo.resolveProfileForPrinter(sampleUsbPrinter(vid = 1208, pid = 2201))
        assertTrue(vidPidOutcome is DriverResolveOutcome.DownloadedFromCdn)
        assertEquals(DriverMatchCriteria.VID_PID, vidPidOutcome.matchCriteria)
        assertTrue(File(repo.getDriversDirectory(), "epson_l350.json").exists())
        assertFalse(File(repo.getDriversDirectory(), "epson_l350.json.tmp").exists())

        // 2) MFG + MDL match (unknown PID)
        val mfgMdlPrinter = sampleUsbPrinter(
            vid = 0x9999,
            pid = 0x0001,
            mfg = "Canon",
            mdl = "PIXMA G2010",
            cmd = emptyList(),
            family = PrinterProtocolFamily.CANON_IVEC,
        )
        val mfgOutcome = repo.resolveProfileForPrinter(mfgMdlPrinter, forceRefresh = true)
        assertTrue(mfgOutcome is DriverResolveOutcome.DownloadedFromCdn)
        assertEquals(DriverMatchCriteria.MFG_MDL, mfgOutcome.matchCriteria)
        assertEquals("canon_ip2770", mfgOutcome.profile.id)

        // 3) CMD token match (generic brand/model)
        val cmdPrinter = sampleUsbPrinter(
            vid = 0x8888,
            pid = 0x0002,
            mfg = "UnknownOEM",
            mdl = "OfficePrinter 99",
            cmd = listOf("PCLXL", "PCL5"),
            family = PrinterProtocolFamily.HP_PCL,
        )
        val cmdOutcome = repo.resolveProfileForPrinter(cmdPrinter, forceRefresh = true)
        assertTrue(cmdOutcome is DriverResolveOutcome.DownloadedFromCdn)
        assertEquals(DriverMatchCriteria.CMD_TOKEN, cmdOutcome.matchCriteria)
        assertEquals("hp_pcl_generic", cmdOutcome.profile.id)
    }

    @Test
    fun rejectsTamperedSha256AndOversizedPayloadsWithSafeFallback() = runTest {
        val rootDir = tempFolder.newFolder("app_files_tampered")
        val tamperedFetcher = DriverHttpFetcher { url, maxBytes ->
            if (url.endsWith("drivers-index.json")) {
                sampleIndexJson(
                    epsonSha = "0000000000000000000000000000000000000000000000000000000000000000",
                ).toByteArray(Charsets.UTF_8)
            } else {
                assertTrue(maxBytes <= DriverProfileRepository.MAX_PROFILE_BYTES)
                SAMPLE_EPSON_L350_JSON.toByteArray(Charsets.UTF_8)
            }
        }

        val repo = DriverProfileRepository(filesDir = rootDir, httpFetcher = tamperedFetcher)
        val outcome = repo.resolveProfileForPrinter(sampleUsbPrinter(vid = 1208, pid = 2201))

        assertTrue(outcome is DriverResolveOutcome.BuiltInGenericFallback)
        assertFalse(File(repo.getDriversDirectory(), "epson_l350.json").exists())
        assertEquals(PrinterProtocolFamily.EPSON_ESCP2, outcome.profile.protocolFamily)
    }

    @Test
    fun offlineNetworkFailureUsesBuiltInGenericProfile() = runTest {
        val rootDir = tempFolder.newFolder("app_files_offline")
        val offlineFetcher = DriverHttpFetcher { _, _ -> throw IOException("No network") }

        val repo = DriverProfileRepository(filesDir = rootDir, httpFetcher = offlineFetcher)
        val outcome = repo.resolveProfileForPrinter(
            sampleUsbPrinter(vid = 1208, pid = 2201, family = PrinterProtocolFamily.EPSON_ESCP2),
        )

        assertTrue(outcome is DriverResolveOutcome.BuiltInGenericFallback)
        assertEquals(DriverProfileSource.BUILT_IN_GENERIC, outcome.profile.source)
        assertEquals(listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6), outcome.profile.supportedPapers)
    }

    @Test
    fun sanitizeIdBlocksPathTraversalAndBundledRepoChecksumsAreValid() {
        assertNull(DriverProfileRepository.sanitizeId("../etc/passwd"))
        assertNull(DriverProfileRepository.sanitizeId("foo/bar"))
        assertNotNull(DriverProfileRepository.sanitizeId("epson_l350"))

        val repoRoot = listOf(File("."), File(".."))
            .firstOrNull { File(it, "drivers/drivers-index.json").exists() }
        if (repoRoot != null) {
            val indexBytes = File(repoRoot, "drivers/drivers-index.json").readBytes()
            val entries = DriverProfileRepository.parseIndexJson(indexBytes)
            assertTrue(entries.size >= 9)
            entries.forEach { entry ->
                val profileFile = File(repoRoot, entry.profilePath)
                assertTrue("Missing ${entry.profilePath}", profileFile.exists())
                val bytes = profileFile.readBytes()
                assertTrue(bytes.size <= DriverProfileRepository.MAX_PROFILE_BYTES)
                assertEquals(
                    "SHA-256 mismatch for ${entry.id}",
                    entry.sha256.lowercase(),
                    DriverProfileRepository.sha256Hex(bytes).lowercase(),
                )
            }
        }
    }

    @Test
    fun systemPrintServiceMapsF4ThermalAndStartsStopsCleanly() {
        assertEquals(
            PaperSize.F4,
            MassPrintSystemService.mapMediaSizeToPaper(MassPrintSystemService.MEDIA_SIZE_F4, PaperSize.A4),
        )
        assertEquals(
            PaperSize.THERMAL_58,
            MassPrintSystemService.mapMediaSizeToPaper(MassPrintSystemService.MEDIA_SIZE_THERMAL_58, PaperSize.A4),
        )
        assertEquals(
            PaperSize.THERMAL_80,
            MassPrintSystemService.mapMediaSizeToPaper(MassPrintSystemService.MEDIA_SIZE_THERMAL_80, PaperSize.A4),
        )
        assertEquals(
            PaperSize.A6,
            MassPrintSystemService.mapMediaSizeToPaper(PrintAttributes.MediaSize.ISO_A6, PaperSize.A4),
        )

        val printer = sampleUsbPrinter(vid = 1208, pid = 2201)
        val attrs = PrintAttributes.Builder()
            .setMediaSize(MassPrintSystemService.MEDIA_SIZE_F4)
            .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
            .setResolution(PrintAttributes.Resolution("dpi_720", "720 DPI", 720, 720))
            .build()
        val config = MassPrintSystemService.buildConfigFromAttributes(attrs, printer, copies = 3)
        assertEquals(PaperSize.F4, config.paperSize)
        assertEquals(PrintColorMode.MONOCHROME, config.colorMode)
        assertEquals(PrintQuality.SHARP_PHOTO, config.quality)
        assertEquals(3, config.copies)

        assertEquals(
            listOf(1, 2, 3),
            MassPrintSystemService.resolvePageNumbersFromPrintInfo(arrayOf(PageRange(0, 2)), totalPages = 5),
        )
        assertEquals(
            listOf(1, 2, 3, 4),
            MassPrintSystemService.resolvePageNumbersFromPrintInfo(arrayOf(PageRange.ALL_PAGES), totalPages = 4),
        )

        val serviceController = Robolectric.buildService(MassPrintSystemService::class.java)
        val service = serviceController.create().get()
        assertNotNull(service)
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotNull(context.packageManager)
        serviceController.destroy()
    }

    private fun sampleUsbPrinter(
        vid: Int,
        pid: Int,
        mfg: String = "Epson",
        mdl: String = "L350",
        cmd: List<String> = listOf("ESCPL2"),
        family: PrinterProtocolFamily = PrinterProtocolFamily.EPSON_ESCP2,
    ): DiscoveredPrinter = DiscoveredPrinter(
        id = "usb:$vid:$pid:/dev/bus/usb/001/002",
        displayName = "$mfg $mdl",
        transport = PrinterTransport.USB_OTG,
        protocolFamily = family,
        vendorId = vid,
        productId = pid,
        manufacturer = mfg,
        modelName = mdl,
        commandSets = cmd,
        capabilitiesSummary = "USB OTG Test",
        supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
        defaultPaper = PaperSize.A4,
    )

    private fun sampleIndexJson(
        epsonSha: String,
        canonSha: String = epsonSha,
        hpSha: String = epsonSha,
    ): String = """
        {
          "schemaVersion": 1,
          "drivers": [
            {
              "id": "epson_l350",
              "brand": "Epson",
              "model": "L350",
              "modelAliases": ["L350", "L120"],
              "vendorId": 1208,
              "productId": 2201,
              "cmdTokens": ["ESCPL2"],
              "protocolFamily": "EPSON_ESCP2",
              "profilePath": "drivers/profiles/epson_l350.json",
              "sha256": "$epsonSha"
            },
            {
              "id": "canon_ip2770",
              "brand": "Canon",
              "model": "PIXMA iP2770",
              "modelAliases": ["G2010", "iP2770"],
              "vendorId": 1193,
              "productId": 4306,
              "cmdTokens": ["IVEC"],
              "protocolFamily": "CANON_IVEC",
              "profilePath": "drivers/profiles/canon_ip2770.json",
              "sha256": "$canonSha"
            },
            {
              "id": "hp_pcl_generic",
              "brand": "HP",
              "model": "PCL Universal",
              "modelAliases": ["DeskJet"],
              "vendorId": 1008,
              "productId": null,
              "cmdTokens": ["PCLXL", "PCL5"],
              "protocolFamily": "HP_PCL",
              "profilePath": "drivers/profiles/hp_pcl_generic.json",
              "sha256": "$hpSha"
            }
          ]
        }
    """.trimIndent()

    companion object {
        private const val SAMPLE_EPSON_L350_JSON = """
            {
              "schemaVersion": 1,
              "id": "epson_l350",
              "brand": "Epson",
              "model": "L350",
              "vendorId": 1208,
              "productId": 2201,
              "protocolFamily": "EPSON_ESCP2",
              "colorCapable": true,
              "dpiOptions": [360, 720],
              "defaultDpi": 360,
              "marginMm": 3,
              "supportedPapers": ["A4", "F4", "A6"]
            }
        """

        private const val SAMPLE_CANON_JSON = """
            {
              "schemaVersion": 1,
              "id": "canon_ip2770",
              "brand": "Canon",
              "model": "PIXMA iP2770",
              "vendorId": 1193,
              "productId": 4306,
              "protocolFamily": "CANON_IVEC",
              "colorCapable": true,
              "dpiOptions": [360, 600],
              "defaultDpi": 360,
              "marginMm": 4,
              "supportedPapers": ["A4", "F4", "A6"]
            }
        """

        private const val SAMPLE_HP_JSON = """
            {
              "schemaVersion": 1,
              "id": "hp_pcl_generic",
              "brand": "HP",
              "model": "PCL Universal",
              "vendorId": 1008,
              "productId": null,
              "protocolFamily": "HP_PCL",
              "colorCapable": true,
              "dpiOptions": [300, 600],
              "defaultDpi": 300,
              "marginMm": 4,
              "supportedPapers": ["A4", "F4", "A6"]
            }
        """
    }
}

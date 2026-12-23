package com.example

import com.example.data.AccountRole
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.STORAGE_FULL_MESSAGE
import com.example.data.StorageProviderConfig
import com.example.data.StorageProviderRouter
import com.example.data.UploadRouteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageRoutingTest {

    private fun account(
        id: String,
        role: AccountRole,
        capacityBytes: Long,
        usedBytes: Long,
        priority: Long = 10L,
        status: ProviderStatus = ProviderStatus.CONNECTED,
        enabled: Boolean = true,
        verified: Boolean = true,
    ) = StorageProviderConfig(
        id = id,
        name = id,
        accountRole = role.name,
        providerType = ProviderType.IMAGEKIT.name,
        verifiedCapacityBytes = capacityBytes,
        usedBytes = usedBytes,
        priority = priority,
        status = status.name,
        enabled = enabled,
        verified = verified,
    )

    @Test
    fun routesToDefaultFirstWhenSpaceAvailable() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 200L, priority = 0L)
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 2000L, usedBytes = 0L, priority = 1L)

        val result = StorageProviderRouter.resolveUploadDestination(listOf(extra1, defaultAcct), 500L, backendConfigured = true)
        assertTrue(result is UploadRouteResult.SelectedAccount)
        val selected = result as UploadRouteResult.SelectedAccount
        assertEquals(DEFAULT_IMAGEKIT_ACCOUNT_ID, selected.provider.id)
        assertFalse(selected.isFallbackExtra)
    }

    @Test
    fun fallsBackToExtraWhenDefaultIsFull() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 900L, priority = 0L)
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 2000L, usedBytes = 100L, priority = 1L)

        val result = StorageProviderRouter.resolveUploadDestination(listOf(defaultAcct, extra1), 500L, backendConfigured = true)
        assertTrue(result is UploadRouteResult.SelectedAccount)
        val selected = result as UploadRouteResult.SelectedAccount
        assertEquals("extra_1", selected.provider.id)
        assertTrue(selected.isFallbackExtra)
    }

    @Test
    fun checksNextExtraWhenFirstExtraIsFull() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 1000L, priority = 0L)
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 1000L, usedBytes = 800L, priority = 1L)
        val extra2 = account("extra_2", AccountRole.EXTRA, capacityBytes = 2000L, usedBytes = 500L, priority = 2L)

        val result = StorageProviderRouter.resolveUploadDestination(listOf(defaultAcct, extra1, extra2), 500L, backendConfigured = true)
        assertTrue(result is UploadRouteResult.SelectedAccount)
        assertEquals("extra_2", (result as UploadRouteResult.SelectedAccount).provider.id)
    }

    @Test
    fun returnsStorageFullWhenAllAccountsCannotFitFile() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 900L, priority = 0L)
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 1000L, usedBytes = 700L, priority = 1L)

        val result = StorageProviderRouter.resolveUploadDestination(listOf(defaultAcct, extra1), 500L, backendConfigured = true)
        assertTrue(result is UploadRouteResult.StorageFull)
        assertEquals(STORAGE_FULL_MESSAGE, (result as UploadRouteResult.StorageFull).message)
    }

    @Test
    fun skipsDisconnectedAndUnavailableExtraAccounts() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 1000L, priority = 0L)
        val disconnectedExtra = account("extra_disc", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 1L, status = ProviderStatus.DISCONNECTED)
        val unavailableExtra = account("extra_unavail", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 2L, status = ProviderStatus.UNAVAILABLE)
        val healthyExtra = account("extra_ok", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 3L)

        val result = StorageProviderRouter.resolveUploadDestination(
            listOf(defaultAcct, disconnectedExtra, unavailableExtra, healthyExtra),
            1000L,
            backendConfigured = true,
        )
        assertTrue(result is UploadRouteResult.SelectedAccount)
        assertEquals("extra_ok", (result as UploadRouteResult.SelectedAccount).provider.id)
    }

    @Test
    fun returnsAutomaticallyToDefaultWhenSpaceFreedUp() {
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 2000L, usedBytes = 200L, priority = 1L)
        val defaultFull = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 950L, priority = 0L)
        val firstRoute = StorageProviderRouter.resolveUploadDestination(listOf(defaultFull, extra1), 500L, backendConfigured = true)
        assertEquals("extra_1", (firstRoute as UploadRouteResult.SelectedAccount).provider.id)

        val defaultFreed = defaultFull.copy(usedBytes = 100L)
        val secondRoute = StorageProviderRouter.resolveUploadDestination(listOf(defaultFreed, extra1), 500L, backendConfigured = true)
        assertEquals(DEFAULT_IMAGEKIT_ACCOUNT_ID, (secondRoute as UploadRouteResult.SelectedAccount).provider.id)
    }

    @Test
    fun excludesDisconnectedAndUnavailableFromAvailableCapacity() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 400L, priority = 0L)
        val disconnected = account("extra_disc", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 1L, status = ProviderStatus.DISCONNECTED)
        val unavailable = account("extra_unavail", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 2L, status = ProviderStatus.UNAVAILABLE)

        assertEquals(600L, StorageProviderRouter.totalCloudAvailableBytes(listOf(defaultAcct, disconnected, unavailable)))
        assertEquals(1000L, StorageProviderRouter.totalVerifiedCloudCapacity(listOf(defaultAcct, disconnected, unavailable)))
    }

    @Test
    fun enforcesMaxTwoActiveExtraAccounts() {
        val defaultAcct = account(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, capacityBytes = 1000L, usedBytes = 1000L, priority = 0L)
        val extra1 = account("extra_1", AccountRole.EXTRA, capacityBytes = 1000L, usedBytes = 900L, priority = 1L)
        val extra2 = account("extra_2", AccountRole.EXTRA, capacityBytes = 1000L, usedBytes = 900L, priority = 2L)
        val extra3 = account("extra_3", AccountRole.EXTRA, capacityBytes = 5000L, usedBytes = 0L, priority = 3L)

        val result = StorageProviderRouter.resolveUploadDestination(
            listOf(defaultAcct, extra1, extra2, extra3),
            fileSizeBytes = 500L,
            backendConfigured = true,
        )
        assertTrue(result is UploadRouteResult.StorageFull)
        assertEquals(STORAGE_FULL_MESSAGE, (result as UploadRouteResult.StorageFull).message)
    }
}

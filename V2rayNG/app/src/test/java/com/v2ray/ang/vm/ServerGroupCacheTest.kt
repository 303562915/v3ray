package com.v2ray.ang.vm

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class ServerGroupCacheTest {
    private val cache = mutableMapOf<String, List<ServersCache>>()
    private val lock = Mutex()

    @Test
    fun cachedGroupsIncludingEmptyOnesSkipTheLoader() {
        runBlocking {
            val servers = listOf(ServersCache("node", ProfileItem(configType = EConfigType.VLESS)))
            cache["group"] = servers
            cache["empty"] = emptyList()

            for (groupId in listOf("group", "empty")) {
                val loaded = cache.loadServerGroup(groupId, false, lock) { error("unexpected read") }
                assertSame(cache[groupId], loaded)
            }
        }
    }

    @Test
    fun aRefreshReplacesThePreviousResultOfACacheMiss() {
        runBlocking {
            val initial = listOf(ServersCache("node", ProfileItem(configType = EConfigType.VLESS)))
            val refreshed = emptyList<ServersCache>()

            assertSame(initial, cache.loadServerGroup("group", false, lock) { initial })
            assertSame(initial, cache["group"])
            assertSame(refreshed, cache.loadServerGroup("group", true, lock) { refreshed })
            assertSame(refreshed, cache["group"])
        }
    }
}

package com.v2ray.ang.service

/**
 * A cancellable batch a test service starts and later tears down.
 *
 * Both batches report through [com.v2ray.ang.dto.RealPingEvent] and are owned by the same service,
 * so the service tracks them by this interface instead of by one concrete worker class.
 */
interface ServerTestWorker {
    fun start()

    fun cancel()
}

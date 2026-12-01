package nl.stekkinger.nizi.fakeapi

import nl.stekkinger.nizi.NiziApplication

/**
 * Switch between the real backend and the local SQLite backed fake API.
 */
object FakeApi {
    /** Set to false to talk to the real backend again. */
    const val ENABLED = true

    val database: FakeApiDatabase by lazy { FakeApiDatabase(NiziApplication.instance) }
    val interceptor: FakeApiInterceptor by lazy { FakeApiInterceptor(database) }

    /** Removes all saved data and restores the demo data. */
    fun reset() = database.reset()
}

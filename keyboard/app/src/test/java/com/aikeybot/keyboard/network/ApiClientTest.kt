package com.aikeybot.keyboard.network

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        ApiClient.baseUrl = server.url("/").toString().trimEnd('/')
        ApiClient.apiKey = "test-key"
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun checkStatusParsesTierAndSendsKey() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"ok":true,"tier":"pro","ai_configured":true}""")
        )

        val result = ApiClient.checkStatus()

        assertTrue(result.isSuccess)
        assertEquals("pro", result.getOrNull()?.tier)
        assertEquals("test-key", server.takeRequest().getHeader("X-API-Key"))
    }

    @Test
    fun unauthorizedMapsToApiException() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))

        val result = ApiClient.checkStatus()

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals(401, (error as ApiException).code)
    }

    @Test
    fun aiCheckServerErrorMapsToApiException() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(502).setBody("{\"detail\":\"AI down\"}"))

        val result = ApiClient.checkAi()

        assertTrue(result.isFailure)
        assertEquals(502, (result.exceptionOrNull() as ApiException).code)
    }
}

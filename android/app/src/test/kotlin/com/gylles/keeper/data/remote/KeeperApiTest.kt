package com.gylles.keeper.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/** Runs the real Retrofit client against a local MockWebServer. Never touches the live API. */
class KeeperApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: KeeperApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = ApiFactory.create(server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `listNotes sends GET notes and parses the array`() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                """[{"content":"Hello from API Gateway","title":"API Test","noteId":"4a2f"}]""",
            ),
        )

        val notes = api.listNotes()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/notes", request.path)
        assertEquals(listOf(NoteDto("4a2f", "API Test", "Hello from API Gateway")), notes)
    }

    @Test
    fun `listNotes tolerates unknown fields and missing title`() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""[{"noteId":"1","content":"c","extra":true}]"""),
        )

        assertEquals(NoteDto("1", "", "c"), api.listNotes().single())
    }

    @Test
    fun `createNote sends a JSON body with title and content and reads the wrapped note`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(201).setHeader("Content-Type", "application/json")
                .setBody("""{"message":"ok","note":{"noteId":"n1","title":"T","content":"C"}}"""),
        )

        val response = api.createNote(CreateNoteRequest("T", "C"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/notes", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals("""{"title":"T","content":"C"}""", request.body.readUtf8())
        assertEquals(NoteDto("n1", "T", "C"), response.note)
    }

    @Test
    fun `deleteNote sends DELETE to notes slash id and ignores the body`() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"message":"deleted"}"""))

        api.deleteNote("n1")

        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/notes/n1", request.path)
    }

    @Test
    fun `server errors surface as HttpException`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"boom"}"""))

        try {
            api.listNotes()
            fail("expected HttpException")
        } catch (e: HttpException) {
            assertEquals(500, e.code())
        }
    }
}

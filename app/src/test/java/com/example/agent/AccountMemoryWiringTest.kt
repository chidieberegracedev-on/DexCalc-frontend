package com.example.agent

import com.example.agent.network.AgentApiService
import com.example.agent.viewmodel.friendlyAccountMessage
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AccountMemoryWiringTest {

    /**
     * Regression guard: these two methods once had throwing bodies ("not implemented in fake"). Retrofit executes a
     * default method's body instead of making the HTTP call, so every memory, profile-name and avatar screen failed.
     * Every Retrofit method on the production interface must stay abstract.
     */
    @Test
    fun memoryAndProfileEndpointsAreAbstractRetrofitMethods() {
        val concrete = AgentApiService::class.java.methods
            .filter { !Modifier.isAbstract(it.modifiers) && !Modifier.isStatic(it.modifiers) }
            .map { it.name }
        assertFalse("getAgentMemory must not have a body", "getAgentMemory" in concrete)
        assertFalse("postAgentMemory must not have a body", "postAgentMemory" in concrete)
    }

    @Test
    fun technicalFailuresNeverReachThePerson() {
        val generic = "Something went wrong on our side. Please try again."
        assertEquals(generic, friendlyAccountMessage("getAgentMemory not implemented in fake"))
        assertEquals(generic, friendlyAccountMessage("java.lang.IllegalStateException: boom"))
        assertEquals(generic, friendlyAccountMessage("{\"ok\":false}"))
        assertEquals(generic, friendlyAccountMessage(null))
        assertEquals(generic, friendlyAccountMessage("x".repeat(300)))
    }

    @Test
    fun knownFailuresGetPlainLanguage() {
        assertEquals("You appear to be offline. Check your connection and try again.", friendlyAccountMessage("Unable to resolve host \"api\""))
        assertEquals("Your session has expired. Please sign in again.", friendlyAccountMessage("Authentication session expired or unauthorized"))
        assertEquals("DexCalc memory isn’t available on your account yet.", friendlyAccountMessage("AGENT_MEMORY_FEATURE_DISABLED"))
        assertEquals("That photo is too large. Try a smaller one.", friendlyAccountMessage("Profile photo must be 5 MB or smaller."))
    }

    @Test
    fun alreadyReadableMessagesPassThrough() {
        assertEquals("Memory enabled", friendlyAccountMessage("Memory enabled"))
        assertEquals("Please enter a name.", friendlyAccountMessage("Please enter a name."))
    }
}

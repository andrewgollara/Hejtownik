package pl.hejtownik.core.di

import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertTrue

class KoinCycleControlTest {

    private class A(val b: B)
    private class B(val a: A)

    @Test
    fun aDeliberateCycleFailsToResolve() {
        val app = koinApplication {
            modules(
                module {
                    single<A> { A(get()) }
                    single<B> { B(get()) }
                },
            )
        }
        val failure = runCatching { app.koin.get<A>() }.exceptionOrNull()
        assertTrue(failure != null, "resolving an A -> B -> A cycle must not succeed")
        app.close()
    }
}

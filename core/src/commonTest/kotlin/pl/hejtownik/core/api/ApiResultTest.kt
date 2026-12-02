package pl.hejtownik.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApiResultTest {

    @Test
    fun mapTransformsOkAndPassesErrThrough() {
        val ok: ApiResult<Int> = ApiResult.Ok(2)
        val err: ApiResult<Int> = ApiResult.Err(ApiError.NotFound)
        assertEquals(ApiResult.Ok("2"), ok.map { it.toString() })

        val mapped: ApiResult<String> = err.map { it.toString() }
        assertEquals<ApiResult<*>>(err, mapped)
    }

    @Test
    fun accessorsReturnNullForTheOtherSide() {
        val ok: ApiResult<Int> = ApiResult.Ok(2)
        val err: ApiResult<Int> = ApiResult.Err(ApiError.Server(503))
        assertEquals(2, ok.getOrNull())
        assertNull(ok.errorOrNull())
        assertNull(err.getOrNull())
        assertEquals(ApiError.Server(503), err.errorOrNull())
    }
}

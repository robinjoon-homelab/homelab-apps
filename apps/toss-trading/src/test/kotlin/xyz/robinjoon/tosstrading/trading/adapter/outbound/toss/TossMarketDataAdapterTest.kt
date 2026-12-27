package xyz.robinjoon.tosstrading.trading.adapter.outbound.toss

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MarketSession
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Collections
import java.util.concurrent.TimeUnit

class TossMarketDataAdapterTest {
    private val server = MockWebServer()
    private val clock = TestClock()
    private val origin = server.url("/").toUri()
    private val adapter = TossMarketDataAdapter(clock, TossHttp(origin))
    private val keys = TossKeys("private+id", "private&secret=")
    private val emptyBook = """{"result":{"currency":"USD","timestamp":null,"asks":[],"bids":[]}}"""

    @AfterEach
    fun stop() {
        adapter.close()
        server.shutdown()
    }

    @Test
    fun `등록 검증에서 폼 인코딩한 키로 받은 토큰 하나를 두 종목에 공유한다`() {
        token()
        respond("""{"result":{"candles":[]}}""")
        respond(emptyBook)

        adapter.verify(keys)

        val auth = server.takeRequest()
        assertThat(auth.method).isEqualTo("POST")
        assertThat(auth.path).isEqualTo("/oauth2/token")
        assertThat(auth.getHeader("Content-Type")).isEqualTo("application/x-www-form-urlencoded")
        assertThat(auth.getHeader("Authorization")).isNull()
        assertThat(auth.body.readUtf8()).isEqualTo("grant_type=client_credentials&client_id=private%2Bid&client_secret=private%26secret%3D")
        val candles = server.takeRequest()
        val quote = server.takeRequest()
        assertThat(candles.path).isEqualTo("/api/v1/candles?symbol=SOXX&interval=1m&count=1&adjusted=true&before=2026-03-25T13%3A32%3A00Z")
        assertThat(quote.path).isEqualTo("/api/v1/orderbook?symbol=SOXL")
        for (request in listOf(candles, quote)) {
            assertThat(request.method).isEqualTo("GET")
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer private-token")
            assertThat(request.bodySize).isZero()
        }
    }

    @Test
    fun `휴장일과 전후 영업일의 정규장만 미국 현지 날짜에 연결하고 조기 폐장을 유지한다`() {
        token()
        respond(
            """
            {"result":{
              "today":{"date":"2026-07-03","regularMarket":null},
              "previousBusinessDay":{"date":"2026-07-02","regularMarket":{
                "startTime":"2026-07-02T22:30:00+09:00","endTime":"2026-07-03T02:00:00+09:00"}},
              "nextBusinessDay":{"date":"2026-07-06","preMarket":{"startTime":"2026-07-06T17:00:00+09:00"},
                "regularMarket":{"startTime":"2026-07-06T22:30:00+09:00","endTime":"2026-07-07T05:00:00+09:00"}}
            }}
            """,
        )

        val calendar = adapter.calendar(keys, LocalDate.parse("2026-07-03"))

        assertThat(calendar.today).isNull()
        assertThat(calendar.previous).isEqualTo(
            MarketSession(LocalDate.parse("2026-07-02"), Instant.parse("2026-07-02T13:30:00Z"), Instant.parse("2026-07-02T17:00:00Z")),
        )
        assertThat(calendar.next?.close).isEqualTo(Instant.parse("2026-07-06T20:00:00Z"))
        server.takeRequest()
        assertThat(server.takeRequest().path).isEqualTo("/api/v1/market-calendar/US?date=2026-07-03")
    }

    @Test
    fun `정규장 필드가 통째로 빠진 당일 응답을 휴장일로 확정하지 않는다`() {
        token()
        respond(
            """{"result":{"today":{"date":"2026-07-03"},"previousBusinessDay":{"date":"2026-07-02","regularMarket":null},
            "nextBusinessDay":{"date":"2026-07-06","regularMarket":null}}}""",
        )
        val error = assertThrows<MarketDataException> { adapter.calendar(keys, LocalDate.parse("2026-07-03")) }
        assertThat(error.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
    }

    @Test
    fun `완료 시각을 포함하여 시세를 시간순으로 반환하고 외부 변경을 차단한다`() {
        token()
        respond("""{"result":{"candles":[${candle("32")},${candle("31")}]}}""")

        val candles = adapter.minutes(keys, "SOXX", clock.instant().plusSeconds(60), 200)

        assertThat(candles.map { it.end }).containsExactly(Instant.parse("2026-03-25T13:31:00Z"), Instant.parse("2026-03-25T13:32:00Z"))
        assertThat(candles.first().open).isEqualTo("123.4500".toBigDecimal())
        assertThat(candles.last().close).isEqualTo("123.46".toBigDecimal())
        assertThat(candles.first().volume).isEqualTo("100.33".toBigDecimal())
        assertThatThrownBy { Collections.reverse(candles) }.isInstanceOf(UnsupportedOperationException::class.java)
        server.takeRequest()
        assertThat(server.takeRequest().requestUrl?.queryParameter("before")).isEqualTo("2026-03-25T13:32:00Z")
    }

    @Test
    fun `호가 정렬에 의존하지 않고 최우선 가격과 해당 잔량을 선택하며 빈 호가도 허용한다`() {
        token()
        respond(
            """
            {"result":{"timestamp":"2026-03-25T22:30:00.456+09:00","currency":"USD",
              "asks":[{"price":"185.75","volume":"250"},{"price":"185.70","volume":"410"}],
              "bids":[{"price":"185.60","volume":"320"},{"price":"185.65","volume":"180"}]}}
            """,
        )
        respond(emptyBook)

        val quote = adapter.quote(keys, "SOXL")

        assertThat(quote.at).isEqualTo(Instant.parse("2026-03-25T13:30:00.456Z"))
        assertThat(quote.bid).isEqualTo(QuoteLevel("185.65".toBigDecimal(), "180".toBigDecimal()))
        assertThat(quote.ask).isEqualTo(QuoteLevel("185.70".toBigDecimal(), "410".toBigDecimal()))
        assertThat(adapter.quote(keys, "SOXL")).isEqualTo(MarketQuote(null, null, null))
    }

    @Test
    fun `만료 전 갱신과 교체 키 검증에서만 새 토큰을 요청한다`() {
        token()
        respond(emptyBook)
        respond(emptyBook)
        token("renewed")
        respond(emptyBook)
        token("changed")
        respond(emptyBook)

        adapter.quote(keys, "SOXL")
        clock.advance(39)
        adapter.quote(TossKeys(keys.clientId, keys.clientSecret), "SOXX")
        clock.advance(51)
        adapter.quote(keys, "SOXL")
        adapter.quote(TossKeys(keys.clientId, "updated"), "SOXL")

        val requests = List(7) { server.takeRequest() }
        assertThat(requests.filter { it.method == "GET" }.map { it.getHeader("Authorization") })
            .containsExactly("Bearer private-token", "Bearer private-token", "Bearer renewed", "Bearer changed")
        assertThat(requests[5].body.readUtf8()).contains("client_secret=updated")
    }

    @Test
    fun `401과 발급 제한 뒤에는 같은 키의 토큰 재발급을 30초씩 보류한다`() {
        token()
        respond("denied", 401)
        respond("limited", 429)
        token("new")
        respond(emptyBook)

        repeat(2) {
            assertThat(assertThrows<MarketDataException> { adapter.quote(keys, "SOXL") }.reason).isEqualTo(MarketFailure.AUTHENTICATION)
            clock.advance(15)
        }
        repeat(2) {
            assertThat(assertThrows<MarketDataException> { adapter.quote(keys, "SOXL") }.reason).isEqualTo(MarketFailure.RATE_LIMITED)
            clock.advance(15)
        }
        assertThat(adapter.quote(keys, "SOXL")).isEqualTo(MarketQuote(null, null, null))
        assertThat(server.requestCount).isEqualTo(5)
        assertThat(List(5) { server.takeRequest().method }).containsExactly("POST", "GET", "POST", "POST", "GET")
    }

    @ParameterizedTest
    @CsvSource("401,AUTHENTICATION", "403,FORBIDDEN", "429,RATE_LIMITED", "503,UNAVAILABLE", "400,INVALID_RESPONSE", "200,INVALID_RESPONSE")
    @ExtendWith(OutputCaptureExtension::class)
    fun `잘못된 시세 응답 원문과 인증 정보는 로그와 예외에 남기지 않는다`(
        code: Int,
        reason: MarketFailure,
        output: CapturedOutput,
    ) {
        token()
        respond("private-response ${keys.clientId} ${keys.clientSecret} private-token", code)

        val failure = assertThrows<MarketDataException> { adapter.quote(keys, "SOXL") }

        assertThat(failure.reason).isEqualTo(reason)
        assertThat(output.all + failure.stackTraceToString() + keys.toString())
            .doesNotContain("private-response", keys.clientId, keys.clientSecret, "private-token")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"access_token":"private-token","token_type":"Bearer","expires_in":0}""",
            """{"access_token":"private-token","token_type":"Basic","expires_in":3600}""",
            """{"access_token":"private-token\r\nBad: header","token_type":"Bearer","expires_in":3600}""",
        ],
    )
    fun `유효하지 않은 토큰 응답으로 시세를 조회하지 않는다`(body: String) {
        respond(body)
        val failure = assertThrows<MarketDataException> { adapter.verify(keys) }
        assertThat(failure.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
        assertThat(failure.stackTraceToString()).doesNotContain("private-token")
        assertThat(server.requestCount).isOne()
        assertThat(server.takeRequest().path).isEqualTo("/oauth2/token")
    }

    @Test
    fun `등록 시 두 번째 종목의 호가 오류도 거부한다`() {
        token()
        respond("""{"result":{"candles":[]}}""")
        respond(emptyBook.replace("USD", "KRW"))
        val failure = assertThrows<MarketDataException> { adapter.verify(keys) }
        assertThat(failure.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
    }

    @Test
    fun `시세가 없는 날과 잘못된 영업일 응답을 구별한다`() {
        token()
        respond("""{"result":{"today":{"date":"2026-07-06","regularMarket":null}}}""")
        val failure = assertThrows<MarketDataException> { adapter.calendar(keys, LocalDate.parse("2026-07-03")) }
        assertThat(failure.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
    }

    @Test
    fun `토큰 리다이렉트를 따라가지 않으며 운영 원점을 교체할 수 없다`() {
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/other"))
        token()

        assertThat(assertThrows<MarketDataException> { adapter.verify(keys) }.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
        assertThat(server.requestCount).isOne()
        assertThat(server.takeRequest().path).isEqualTo("/oauth2/token")
        assertThatIllegalArgumentException().isThrownBy { TossHttp(URI.create("https://openapi.tossinvest.com.example.org")) }
    }

    @Test
    fun `기준 이후 봉과 중복 봉 및 달러 이외 통화를 거부한다`() {
        token()
        val duplicate = "${candle("30")},${candle("30")}"
        val wrongCurrency = candle("29").replace("USD", "KRW")
        for (row in listOf(candle("33"), duplicate, wrongCurrency)) {
            respond("""{"result":{"candles":[$row]}}""")
            val failure = assertThrows<MarketDataException> { adapter.minutes(keys, "SOXX", clock.instant(), 2) }
            assertThat(failure.reason).isEqualTo(MarketFailure.INVALID_RESPONSE)
        }
    }

    @Test
    fun `허용되지 않은 심볼과 조회 수 또는 잘못된 키는 전송하지 않는다`() {
        assertThatIllegalArgumentException().isThrownBy { adapter.quote(keys, "SOXL&symbol=ABC") }
        assertThatIllegalArgumentException().isThrownBy { adapter.minutes(keys, "AAPL", clock.instant(), 1) }
        assertThatIllegalArgumentException().isThrownBy { adapter.minutes(keys, "SOXX", clock.instant(), 201) }
        assertThatIllegalArgumentException().isThrownBy { adapter.minutes(keys, "SOXX", clock.instant(), 0) }
        assertThat(assertThrows<MarketDataException> { adapter.verify(TossKeys("id", " ")) }.reason).isEqualTo(MarketFailure.AUTHENTICATION)
        assertThat(server.requestCount).isZero()
    }

    @Test
    fun `본문을 받는 도중 제한 시간을 넘기면 통신 오류를 반환한다`() {
        server.enqueue(MockResponse().setBody("slow").setBodyDelay(1, TimeUnit.SECONDS))
        TossMarketDataAdapter(clock, TossHttp(origin, Duration.ofMillis(200))).use {
            val failure = assertThrows<MarketDataException> { it.verify(keys) }
            assertThat(failure.reason).isEqualTo(MarketFailure.UNAVAILABLE)
        }
    }

    private fun candle(minute: String): String =
        """{"timestamp":"2026-03-25T22:$minute:00+09:00","currency":"USD","openPrice":"123.4500","closePrice":"123.46",
            "highPrice":"124","lowPrice":"123","volume":"100.33"}"""

    private fun token(value: String = "private-token") {
        respond("""{"access_token":"$value","token_type":"Bearer","expires_in":100}""")
    }

    private fun respond(
        body: String,
        code: Int = 200,
    ) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))
    }

    private class TestClock : Clock() {
        private var now = Instant.parse("2026-03-25T13:32:55Z")

        override fun instant(): Instant = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)

        fun advance(seconds: Long) {
            now = now.plusSeconds(seconds)
        }
    }
}

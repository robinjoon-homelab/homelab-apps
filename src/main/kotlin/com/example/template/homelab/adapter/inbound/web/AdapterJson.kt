package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.JsonObject
import tools.jackson.core.JacksonException
import tools.jackson.core.StreamReadFeature
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

class AdapterJson(
    private val mapper: ObjectMapper,
) {
    private val reader =
        mapper
            .readerFor(object : TypeReference<JsonObject>() {})
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)

    fun read(sample: String): JsonObject =
        try {
            reader.readValue<JsonObject?>(sample)
                ?: throw AdapterRuleViolation("sample", "루트가 객체인 JSON을 입력하세요.")
        } catch (failure: JacksonException) {
            val location = failure.location
            val position = if (location == null) "" else " (${location.lineNr}행 ${location.columnNr}열)"
            throw AdapterRuleViolation("sample", "JSON 객체의 형식을 확인하세요.$position", failure)
        }

    fun format(value: JsonObject): String = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(value)

    fun <T> convert(
        value: JsonNode,
        type: Class<T>,
    ): T = mapper.treeToValue(value, type)
}

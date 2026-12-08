package com.hemasundar.utils;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.experimental.UtilityClass;

import java.io.File;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.Map;

/**
 * Shared JSON and YAML serialization/deserialization helpers backed by singleton mappers.
 */
@UtilityClass
public class JavaUtils {
    /** Application-wide local timezone (Dallas, TX — CDT/CST). */
    public static final ZoneId APP_ZONE = ZoneId.of("America/Chicago");

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .findAndRegisterModules();
    private static final YAMLMapper YAML_MAPPER = createYamlMapper();

    private static YAMLMapper createYamlMapper() {
        YAMLMapper mapper = new YAMLMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.findAndRegisterModules();
        return mapper;
    }

    /**
     * Deserializes a YAML string into the specified target type.
     *
     * @param yamlData raw YAML content
     * @param tClass   target class
     * @param <T>      target type
     * @return deserialized object instance
     */
    public static <T> T convertYamlToPojo(String yamlData, Class<T> tClass) {
        try {
            return YAML_MAPPER.readValue(yamlData, tClass);
        } catch (Exception e) {
            throw new RuntimeException("Failed to convert YAML to POJO: " + e.getMessage(), e);
        }
    }

    /**
     * Converts a YAML string into a pretty-printed JSON string.
     *
     * @param yamlData raw YAML content
     * @return formatted JSON string
     */
    public static String convertYamlToJson(String yamlData) {
        try {
            Object pojo = YAML_MAPPER.readValue(yamlData, Object.class);
            return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(pojo);
        } catch (Exception e) {
            throw new RuntimeException("Failed to convert YAML to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Deserializes a JSON string into the specified target type.
     *
     * @param jsonData raw JSON content
     * @param tClass   target class
     * @param <T>      target type
     * @return deserialized object instance
     */
    public static <T> T convertJsonToPojo(String jsonData, Class<T> tClass) {
        try {
            return JSON_MAPPER.readValue(jsonData, tClass);
        } catch (Exception e) {
            throw new RuntimeException("Failed to convert JSON to POJO: " + e.getMessage(), e);
        }
    }

    /**
     * Deserializes JSON content from an {@link java.io.InputStream} into the target type.
     *
     * @param inputStream JSON input stream
     * @param tClass      target class
     * @param <T>         target type
     * @return deserialized object instance
     */
    public static <T> T readJsonStream(InputStream inputStream, Class<T> tClass) {
        try {
            return JSON_MAPPER.readValue(inputStream, tClass);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read JSON stream: " + e.getMessage(), e);
        }
    }

    /**
     * Serializes an object to a compact JSON string.
     *
     * @param value object to serialize
     * @return JSON string representation
     */
    public static String toJson(Object value) {
        try {
            return JSON_MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize object to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Serializes an object to a pretty-printed JSON file.
     *
     * @param targetFile destination file
     * @param value      object to serialize
     */
    public static void writePrettyJsonFile(File targetFile, Object value) {
        try {
            JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValue(targetFile, value);
        } catch (Exception e) {
            throw new RuntimeException("Failed to write JSON file: " + e.getMessage(), e);
        }
    }

    /**
     * Parses a JSON string into a Jackson {@link JsonNode} tree.
     *
     * @param jsonData raw JSON string
     * @return parsed {@link JsonNode}
     */
    public static JsonNode readTree(String jsonData) {
        try {
            return JSON_MAPPER.readTree(jsonData);
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse JSON tree: " + e.getMessage(), e);
        }
    }

    /**
     * Converts an Object (e.g., Map from deserialized JSON) to a typed POJO.
     * Useful for converting nested objects within a larger JSON structure.
     *
     * @param fromValue The source object (Map, LinkedHashMap, etc.)
     * @param toClass   The target class type
     * @param <T>       The target type
     * @return The converted POJO
     */
    public static <T> T convertValue(Object fromValue, Class<T> toClass) {
        return JSON_MAPPER.convertValue(fromValue, toClass);
    }

    /**
     * Converts JSON string to a Map with String keys and typed values.
     * Useful for API responses that return a map of symbol -> data.
     *
     * @param jsonData   The JSON string to parse
     * @param valueClass The class type for map values
     * @param <T>        The value type
     * @return Map of String to T
     */
    public static <T> Map<String, T> convertJsonToMap(String jsonData, Class<T> valueClass) {
        try {
            JavaType mapType = JSON_MAPPER.getTypeFactory()
                    .constructMapType(Map.class, String.class, valueClass);
            return JSON_MAPPER.readValue(jsonData, mapType);
        } catch (Exception e) {
            throw new RuntimeException("Failed to convert JSON to Map: " + e.getMessage(), e);
        }
    }
}

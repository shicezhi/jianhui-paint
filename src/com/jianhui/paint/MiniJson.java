package com.jianhui.paint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 读写器（纯 Java，无 android 依赖，便于单元测试）。
 * 支持 object / array / string / number / boolean / null。
 * 解析结果：Object 映射为 LinkedHashMap&lt;String,Object&gt;，
 * 数组映射为 ArrayList&lt;Object&gt;，整数映射为 Long，小数映射为 Double。
 */
public final class MiniJson {

    private MiniJson() {
    }

    public static class ParseException extends Exception {
        private static final long serialVersionUID = 1L;

        public ParseException(String message) {
            super(message);
        }
    }

    public static Object parse(String text) throws ParseException {
        if (text == null) {
            throw new ParseException("json 为空");
        }
        Parser parser = new Parser(text);
        parser.skipWhitespace();
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (parser.index < text.length()) {
            throw new ParseException("JSON 末尾存在多余字符，位置 " + parser.index);
        }
        return value;
    }

    public static String write(Object value) {
        StringBuilder builder = new StringBuilder(256);
        writeValue(value, builder);
        return builder.toString();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asObject(Object value) {
        if (value instanceof Map) {
            return (Map<String, Object>) value;
        }
        return new LinkedHashMap<String, Object>();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asArray(Object value) {
        if (value instanceof List) {
            return (List<Object>) value;
        }
        return new ArrayList<Object>();
    }

    public static String getString(Map<String, Object> object, String key, String fallback) {
        if (object == null) {
            return fallback;
        }
        Object value = object.get(key);
        if (value instanceof String) {
            return (String) value;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        return fallback;
    }

    public static int getInt(Map<String, Object> object, String key, int fallback) {
        long value = getLong(object, key, fallback);
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) value;
    }

    public static long getLong(Map<String, Object> object, String key, long fallback) {
        if (object == null) {
            return fallback;
        }
        Object value = object.get(key);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong(((String) value).trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    public static boolean getBoolean(Map<String, Object> object, String key, boolean fallback) {
        if (object == null) {
            return fallback;
        }
        Object value = object.get(key);
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            return "true".equalsIgnoreCase(text) || "1".equals(text);
        }
        return fallback;
    }

    public static Map<String, Object> getObject(Map<String, Object> object, String key) {
        if (object == null) {
            return new LinkedHashMap<String, Object>();
        }
        return asObject(object.get(key));
    }

    public static List<Object> getArray(Map<String, Object> object, String key) {
        if (object == null) {
            return new ArrayList<Object>();
        }
        return asArray(object.get(key));
    }

    private static void writeValue(Object value, StringBuilder builder) {
        if (value == null) {
            builder.append("null");
        } else if (value instanceof String) {
            writeQuoted((String) value, builder);
        } else if (value instanceof Boolean) {
            builder.append(((Boolean) value).booleanValue() ? "true" : "false");
        } else if (value instanceof Number) {
            writeNumber((Number) value, builder);
        } else if (value instanceof Map) {
            writeMap(asObject(value), builder);
        } else if (value instanceof List) {
            writeList(asArray(value), builder);
        } else {
            writeQuoted(String.valueOf(value), builder);
        }
    }

    private static void writeNumber(Number number, StringBuilder builder) {
        if (number instanceof Double || number instanceof Float) {
            double d = number.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1.0e15) {
                builder.append((long) d);
                return;
            }
            builder.append(d);
            return;
        }
        builder.append(number.longValue());
    }

    private static void writeMap(Map<String, Object> map, StringBuilder builder) {
        builder.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            first = false;
            writeQuoted(entry.getKey(), builder);
            builder.append(':');
            writeValue(entry.getValue(), builder);
        }
        builder.append('}');
    }

    private static void writeList(List<Object> list, StringBuilder builder) {
        builder.append('[');
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            writeValue(list.get(i), builder);
        }
        builder.append(']');
    }

    private static void writeQuoted(String text, StringBuilder builder) {
        builder.append('"');
        if (text != null) {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '"':
                        builder.append("\\\"");
                        break;
                    case '\\':
                        builder.append("\\\\");
                        break;
                    case '\n':
                        builder.append("\\n");
                        break;
                    case '\r':
                        builder.append("\\r");
                        break;
                    case '\t':
                        builder.append("\\t");
                        break;
                    case '\b':
                        builder.append("\\b");
                        break;
                    case '\f':
                        builder.append("\\f");
                        break;
                    default:
                        if (c < 0x20) {
                            String hex = Integer.toHexString(c);
                            builder.append("\\u");
                            for (int p = hex.length(); p < 4; p++) {
                                builder.append('0');
                            }
                            builder.append(hex);
                        } else {
                            builder.append(c);
                        }
                        break;
                }
            }
        }
        builder.append('"');
    }

    private static final class Parser {
        private final String source;
        private int index;

        Parser(String source) {
            this.source = source;
        }

        void skipWhitespace() {
            while (index < source.length()) {
                char c = source.charAt(index);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    index++;
                } else {
                    break;
                }
            }
        }

        Object readValue() throws ParseException {
            skipWhitespace();
            if (index >= source.length()) {
                throw new ParseException("JSON 意外结束");
            }
            char c = source.charAt(index);
            switch (c) {
                case '{':
                    return readObject();
                case '[':
                    return readArray();
                case '"':
                    return readString();
                case 't':
                    expectWord("true");
                    return Boolean.TRUE;
                case 'f':
                    expectWord("false");
                    return Boolean.FALSE;
                case 'n':
                    expectWord("null");
                    return null;
                default:
                    return readNumber();
            }
        }

        private Map<String, Object> readObject() throws ParseException {
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            index++; // {
            skipWhitespace();
            if (index < source.length() && source.charAt(index) == '}') {
                index++;
                return result;
            }
            while (true) {
                skipWhitespace();
                if (index >= source.length() || source.charAt(index) != '"') {
                    throw new ParseException("对象键必须为字符串，位置 " + index);
                }
                String key = readString();
                skipWhitespace();
                if (index >= source.length() || source.charAt(index) != ':') {
                    throw new ParseException("对象缺少冒号，位置 " + index);
                }
                index++;
                Object value = readValue();
                result.put(key, value);
                skipWhitespace();
                if (index >= source.length()) {
                    throw new ParseException("对象未闭合");
                }
                char c = source.charAt(index);
                if (c == ',') {
                    index++;
                    continue;
                }
                if (c == '}') {
                    index++;
                    return result;
                }
                throw new ParseException("对象格式错误，位置 " + index);
            }
        }

        private List<Object> readArray() throws ParseException {
            List<Object> result = new ArrayList<Object>();
            index++; // [
            skipWhitespace();
            if (index < source.length() && source.charAt(index) == ']') {
                index++;
                return result;
            }
            while (true) {
                result.add(readValue());
                skipWhitespace();
                if (index >= source.length()) {
                    throw new ParseException("数组未闭合");
                }
                char c = source.charAt(index);
                if (c == ',') {
                    index++;
                    continue;
                }
                if (c == ']') {
                    index++;
                    return result;
                }
                throw new ParseException("数组格式错误，位置 " + index);
            }
        }

        private String readString() throws ParseException {
            index++; // "
            StringBuilder builder = new StringBuilder();
            while (index < source.length()) {
                char c = source.charAt(index++);
                if (c == '"') {
                    return builder.toString();
                }
                if (c == '\\') {
                    if (index >= source.length()) {
                        throw new ParseException("字符串转义不完整");
                    }
                    char escaped = source.charAt(index++);
                    switch (escaped) {
                        case '"':
                            builder.append('"');
                            break;
                        case '\\':
                            builder.append('\\');
                            break;
                        case '/':
                            builder.append('/');
                            break;
                        case 'b':
                            builder.append('\b');
                            break;
                        case 'f':
                            builder.append('\f');
                            break;
                        case 'n':
                            builder.append('\n');
                            break;
                        case 'r':
                            builder.append('\r');
                            break;
                        case 't':
                            builder.append('\t');
                            break;
                        case 'u':
                            if (index + 4 > source.length()) {
                                throw new ParseException("\\u 转义不完整");
                            }
                            String hex = source.substring(index, index + 4);
                            index += 4;
                            try {
                                builder.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new ParseException("\\u 转义非法: " + hex);
                            }
                            break;
                        default:
                            throw new ParseException("未知转义字符: " + escaped);
                    }
                } else {
                    builder.append(c);
                }
            }
            throw new ParseException("字符串未闭合");
        }

        private void expectWord(String word) throws ParseException {
            if (index + word.length() > source.length()
                    || !source.regionMatches(index, word, 0, word.length())) {
                throw new ParseException("期望 " + word + "，位置 " + index);
            }
            index += word.length();
        }

        private Object readNumber() throws ParseException {
            int start = index;
            boolean floating = false;
            if (index < source.length() && (source.charAt(index) == '-' || source.charAt(index) == '+')) {
                index++;
            }
            while (index < source.length()) {
                char c = source.charAt(index);
                if (c >= '0' && c <= '9') {
                    index++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    floating = true;
                    index++;
                } else {
                    break;
                }
            }
            if (start == index) {
                throw new ParseException("无法识别的 JSON 值，位置 " + index);
            }
            String token = source.substring(start, index);
            try {
                if (floating) {
                    return Double.valueOf(token);
                }
                return Long.valueOf(token);
            } catch (NumberFormatException e) {
                throw new ParseException("数字格式错误: " + token);
            }
        }
    }
}

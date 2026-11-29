package todolist.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 工具类：支持 Map、List、String、Number、Boolean 与 null 的
 * 双向转换，完全基于 JDK 标准库实现，无需任何第三方依赖。
 * <p>解析采用「递归下降」算法：从第一个字符开始，遇到 { 解析对象、
 * 遇到 [ 解析数组、遇到 " 解析字符串……逐层向下递归。这是编译原理中
 * 最经典的语法分析方法，代码量小但足够完成本项目数据的序列化需求。</p>
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    // ==================== 序列化（对象 -> JSON 文本） ====================

    /** 把任意支持的结构序列化为 JSON 文本。 */
    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value);
        return sb.toString();
    }

    private static void writeValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Map) {
            writeMap(sb, (Map<?, ?>) value);
        } else if (value instanceof List) {
            writeList(sb, (List<?>) value);
        } else if (value instanceof String) {
            writeString(sb, (String) value);
        } else if (value instanceof Boolean) {
            sb.append(value.toString());
        } else if (value instanceof Number) {
            sb.append(value.toString());
        } else {
            // 其他类型一律按字符串写出，保证不丢数据
            writeString(sb, value.toString());
        }
    }

    private static void writeMap(StringBuilder sb, Map<?, ?> map) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            writeString(sb, String.valueOf(e.getKey()));
            sb.append(':');
            writeValue(sb, e.getValue());
        }
        sb.append('}');
    }

    private static void writeList(StringBuilder sb, List<?> list) {
        sb.append('[');
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            writeValue(sb, list.get(i));
        }
        sb.append(']');
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:
                    if (c < 0x20) {
                        // 不可见控制字符统一转成反斜杠 u 开头的 Unicode 转义
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    // ==================== 解析（JSON 文本 -> 对象） ====================

    /** 解析 JSON 文本，返回 Map / List / String / Double / Boolean / null。 */
    public static Object parse(String text) {
        Parser p = new Parser(text);
        Object result = p.parseValue();
        p.skipWhitespace();
        if (!p.isEnd()) {
            throw new IllegalArgumentException("JSON 末尾存在多余字符，位置：" + p.pos);
        }
        return result;
    }

    /** 递归下降解析器：pos 始终指向下一个待处理字符。 */
    private static class Parser {
        final String text;
        int pos;

        Parser(String text) {
            this.text = text;
            this.pos = 0;
        }

        boolean isEnd() {
            return pos >= text.length();
        }

        char peek() {
            if (isEnd()) {
                throw new IllegalArgumentException("JSON 意外结束");
            }
            return text.charAt(pos);
        }

        char next() {
            char c = peek();
            pos++;
            return c;
        }

        void expect(char c) {
            if (next() != c) {
                throw new IllegalArgumentException("JSON 语法错误：期望 '" + c + "'，位置：" + (pos - 1));
            }
        }

        void skipWhitespace() {
            while (!isEnd() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        Object parseValue() {
            skipWhitespace();
            char c = peek();
            switch (c) {
                case '{': return parseObject();
                case '[': return parseArray();
                case '"': return parseString();
                case 't': expectWord("true");  return Boolean.TRUE;
                case 'f': expectWord("false"); return Boolean.FALSE;
                case 'n': expectWord("null");  return null;
                default:  return parseNumber();
            }
        }

        void expectWord(String word) {
            if (!text.regionMatches(pos, word, 0, word.length())) {
                throw new IllegalArgumentException("JSON 语法错误：非法字面量，位置：" + pos);
            }
            pos += word.length();
        }

        Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new java.util.LinkedHashMap<String, Object>();
            skipWhitespace();
            if (peek() == '}') {          // 空对象 {}
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                char c = next();
                if (c == '}') {
                    return map;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("JSON 语法错误：期望 ',' 或 '}'，位置：" + (pos - 1));
                }
            }
        }

        List<Object> parseArray() {
            expect('[');
            List<Object> list = new ArrayList<Object>();
            skipWhitespace();
            if (peek() == ']') {          // 空数组 []
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                char c = next();
                if (c == ']') {
                    return list;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("JSON 语法错误：期望 ',' 或 ']'，位置：" + (pos - 1));
                }
            }
        }

        String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = next();
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {          // 处理转义字符
                    char esc = next();
                    switch (esc) {
                        case '"':  sb.append('"');  break;
                        case '\\': sb.append('\\'); break;
                        case '/':  sb.append('/');  break;
                        case 'n':  sb.append('\n'); break;
                        case 'r':  sb.append('\r'); break;
                        case 't':  sb.append('\t'); break;
                        case 'b':  sb.append('\b'); break;
                        case 'f':  sb.append('\f'); break;
                        case 'u':  // 反斜杠 u + 4 位十六进制的 Unicode 转义
                            sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default:
                            throw new IllegalArgumentException("JSON 语法错误：非法转义 \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        Object parseNumber() {
            int start = pos;
            while (!isEnd() && "+-0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            String num = text.substring(start, pos);
            if (num.isEmpty()) {
                throw new IllegalArgumentException("JSON 语法错误：非法数字，位置：" + start);
            }
            try {
                return Double.valueOf(num);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("JSON 语法错误：数字格式不正确：" + num);
            }
        }
    }
}

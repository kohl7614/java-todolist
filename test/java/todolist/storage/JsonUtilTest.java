package todolist.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class JsonUtilTest {

    @Test
    void roundTripsNestedJsonValuesAndEscapes() {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("text", "中文 \"quoted\" \\ line\nnext");
        root.put("number", Double.valueOf(42.5));
        root.put("flag", Boolean.TRUE);
        root.put("nothing", null);
        List<Object> array = new ArrayList<Object>();
        array.add("a");
        array.add(Double.valueOf(2));
        root.put("items", array);

        Object parsed = JsonUtil.parse(JsonUtil.write(root));
        assertEquals(root, parsed);
    }

    @Test
    void parsesUnicodeEscapesAndNull() {
        assertEquals("任务", JsonUtil.parse("\"\\u4efb\\u52a1\""));
        assertNull(JsonUtil.parse("null"));
    }
}

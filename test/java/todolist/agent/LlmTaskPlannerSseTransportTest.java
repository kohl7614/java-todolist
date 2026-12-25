package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

class LlmTaskPlannerSseTransportTest {

    @Test
    void readsDataLinesOverHttpStopsAtDoneAndSurfacesHttpErrors() throws Exception {
        final AtomicReference<String> authorization = new AtomicReference<String>();
        final AtomicReference<String> requestBody = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/sse", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                requestBody.set(readBody(exchange.getRequestBody()));
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                OutputStream out = exchange.getResponseBody();
                try {
                    out.write((": keep-alive\r\n\r\n"
                            + "data: {\"n\":1}\r\n\r\n"
                            + "event: ignored\r\n"
                            + "data: {\"n\":2}  \r\n\r\n"
                            + "data: [DONE]\r\n\r\n"
                            + "data: {\"n\":3}\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                } finally {
                    out.close();
                    exchange.close();
                }
            }
        });
        server.createContext("/bad", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                readBody(exchange.getRequestBody());
                byte[] body = "{\"error\":\"bad key\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, body.length);
                OutputStream out = exchange.getResponseBody();
                out.write(body);
                out.close();
                exchange.close();
            }
        });
        server.start();
        try {
            final List<String> data = new ArrayList<String>();
            LlmTaskPlanner.HttpSseTransport transport = new LlmTaskPlanner.HttpSseTransport();
            transport.post("http://127.0.0.1:" + server.getAddress().getPort() + "/sse",
                    "test-key", "{\"hello\":true}", new LlmTaskPlanner.StreamHandler() {
                        @Override
                        public void onData(String line) {
                            data.add(line);
                        }
                    });
            assertEquals(Arrays.asList("{\"n\":1}", "{\"n\":2}"), data);
            assertEquals("Bearer test-key", authorization.get());
            assertEquals("{\"hello\":true}", requestBody.get());

            IOException error = assertThrows(IOException.class,
                    () -> transport.post("http://127.0.0.1:"
                                    + server.getAddress().getPort() + "/bad",
                            "test-key", "{}", new LlmTaskPlanner.StreamHandler() {
                                @Override
                                public void onData(String line) {
                                }
                            }));
            assertTrue(error.getMessage().contains("HTTP 401"));
            assertTrue(error.getMessage().contains("bad key"));
        } finally {
            server.stop(0);
        }
    }

    private static String readBody(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[256];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        input.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}

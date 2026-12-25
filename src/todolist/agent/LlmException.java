package todolist.agent;

/** 可选联网增强的配置/网络/响应错误；消息面向用户，不含 API key。 */
public class LlmException extends Exception {

    private static final long serialVersionUID = 1L;

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}

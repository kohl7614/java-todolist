package todolist.exception;

/**
 * 任务数据不合法时抛出的异常。
 * <p>例如：标题为空、标题超长等。由 TaskService 的校验方法抛出，
 * 界面层捕获后弹出友好的错误提示。</p>
 */
public class TaskValidationException extends TaskException {

    private static final long serialVersionUID = 1L;

    public TaskValidationException(String message) {
        super(message);
    }
}

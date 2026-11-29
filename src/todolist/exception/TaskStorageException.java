package todolist.exception;

/**
 * 任务数据读写失败时抛出的异常。
 * <p>例如：数据文件无法创建、JSON 解析失败、磁盘写入出错等。
 * 它包装了底层 IOException，避免存储细节泄漏到界面层。</p>
 */
public class TaskStorageException extends TaskException {

    private static final long serialVersionUID = 1L;

    public TaskStorageException(String message) {
        super(message);
    }

    public TaskStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}

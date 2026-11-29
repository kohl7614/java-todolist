package todolist.exception;

/**
 * 任务模块业务异常的公共父类（受检异常）。
 * <p>统一异常体系的好处是：界面层只需要捕获这一种异常，
 * 即可拿到所有业务错误信息；具体错误类型通过其子类表达，
 * 体现了「继承 + 多态」的异常处理思想。</p>
 */
public class TaskException extends Exception {

    private static final long serialVersionUID = 1L;

    public TaskException(String message) {
        super(message);
    }

    public TaskException(String message, Throwable cause) {
        super(message, cause);
    }
}

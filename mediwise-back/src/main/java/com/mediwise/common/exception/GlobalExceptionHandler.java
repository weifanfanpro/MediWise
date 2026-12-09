package com.mediwise.common.exception;

import com.mediwise.common.result.R;
import com.mediwise.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：把异常统一转换成 {@link R} 结构。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：原样透传业务码与文案，登录失败、账号禁用等走这里。
     *
     * @param e 业务异常
     * @return 失败响应
     */
    @ExceptionHandler(BizException.class)
    public R<?> handleBizException(BizException e) {
        log.warn("业务异常: {}", e.getMessage());
        return R.fail(e.getCode(), e.getMessage());
    }

    /**
     * 参数校验失败：取第一条字段错误，拼成「字段名: 提示」，方便客户端定位问题。
     *
     * @param e 参数校验异常
     * @return 失败响应，业务码为 {@link ResultCode#PARAM_ERROR}
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<?> handleValidException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .findFirst()
                .orElse("参数校验失败");
        return R.fail(ResultCode.PARAM_ERROR.getCode(), message);
    }

    /**
     * 请求方法不支持 / 路径未注册：多为后端未热更新到最新接口。
     */
    @ExceptionHandler({
            HttpRequestMethodNotSupportedException.class,
            NoResourceFoundException.class
    })
    public R<?> handleNotFound(Exception e) {
        log.warn("接口未命中: {}", e.getMessage());
        return R.fail(ResultCode.PARAM_ERROR.getCode(), "接口不存在或服务未更新，请重启后端后重试");
    }

    /**
     * 兜底异常：只记录日志，对客户端返回通用提示，不泄露堆栈或 SQL 细节。
     *
     * @param e 未预期的异常
     * @return 失败响应，业务码为 {@link ResultCode#SYSTEM_ERROR}
     */
    @ExceptionHandler(Exception.class)
    public R<?> handleException(Exception e) {
        log.error("系统异常", e);
        return R.fail(ResultCode.SYSTEM_ERROR);
    }
}

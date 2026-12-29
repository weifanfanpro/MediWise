package com.mediwise.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediwise.common.result.R;
import com.mediwise.common.result.ResultCode;
import com.mediwise.common.util.JwtUtil;
import com.mediwise.common.util.RedisUtil;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

import static com.mediwise.common.constant.AppConstants.REDIS_TOKEN_PREFIX;

/**
 * App 端 JWT 鉴权拦截器。
 * <p>校验顺序：请求方法（放行 OPTIONS 预检）→ 请求头格式 → JWT 验签与过期 → 与 Redis 中的当前会话比对。
 * 最后一步是「单点登录」的实现：同一用户重新登录后 Redis 里换成新 token，
 * 旧 token 即使签名有效、未到期，也会在这里被判为无效。</p>
 * <p>失败时按错误类型返回不同的业务码，客户端据此区别处理：</p>
 * <ul>
 *   <li>{@link ResultCode#TOKEN_EXPIRED}（1002）：token 过期，提示重新登录；</li>
 *   <li>{@link ResultCode#UNAUTHORIZED}（1001）：未携带、伪造或在别处登录被顶掉。</li>
 * </ul>
 * <p>业务码采用 HTTP 200 返回，让客户端走统一的 {@code {code,message,data}} 解析路径；
 * 缺少请求头时仍返回 HTTP 401，便于网关/日志层直接识别未登录流量。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtInterceptor implements HandlerInterceptor {

    /** 请求头名称 */
    private static final String HEADER_AUTHORIZATION = "Authorization";

    /** Bearer 方案前缀（含一个空格） */
    private static final String BEARER_PREFIX = "Bearer ";

    /** 鉴权通过后写入请求域的属性名，Controller 通过它拿到当前用户主键 */
    public static final String ATTR_USER_ID = "userId";

    /** JWT 签发与解析工具 */
    private final JwtUtil jwtUtil;
    /** Redis 操作封装，用于校验 token 是否仍为该用户当前会话 */
    private final RedisUtil redisUtil;
    /** JSON 序列化器，用于将失败响应写入响应体 */
    private final ObjectMapper objectMapper;

    /**
     * {@inheritDoc}
     *
     * <p>实现：依次放行 OPTIONS 预检、校验 Bearer 请求头格式、JWT 验签与有效期、
     * 与 Redis 中保存的当前会话 token 做字符串比对（实现单点登录/挤下线）。
     * 通过后把用户主键写入请求属性 {@link #ATTR_USER_ID} 供 {@code Controller} 使用；
     * 失败时直接写出 {@code R.fail} 响应并返回 false 中断后续处理。</p>
     *
     * @param request  当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param handler  目标处理器对象
     * @return true 放行请求；false 鉴权失败已写出响应，不再继续执行
     * @throws Exception 写出错误响应时发生 IO 异常或签名声明的其他异常
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        // 跨域预检请求不带 Authorization，必须放行，否则浏览器拿不到 CORS 响应头
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String authHeader = request.getHeader(HEADER_AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            // 完全没带凭证：保留 HTTP 401 语义，同时补上统一响应体
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, ResultCode.UNAUTHORIZED);
            return false;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        String userId;
        try {
            userId = jwtUtil.getUserIdFromToken(token);
        } catch (ExpiredJwtException e) {
            // 验签通过但已过期：先走这里，客户端可以据此提示「登录已过期」
            writeError(response, HttpServletResponse.SC_OK, ResultCode.TOKEN_EXPIRED);
            return false;
        } catch (Exception e) {
            // 签名不对、格式错误、被篡改：与「未登录」同等对待，不回显具体原因
            log.warn("JWT 校验失败: {}", e.getMessage());
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, ResultCode.UNAUTHORIZED);
            return false;
        }

        // 与 Redis 中的当前会话比对：不等说明该 token 已被后来的登录顶掉
        String cachedToken = redisUtil.get(REDIS_TOKEN_PREFIX + userId);
        if (cachedToken == null || !cachedToken.equals(token)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, ResultCode.UNAUTHORIZED);
            return false;
        }

        request.setAttribute(ATTR_USER_ID, userId);
        return true;
    }

    /**
     * 输出统一结构的鉴权失败响应。
     *
     * @param response   HTTP 响应
     * @param httpStatus HTTP 状态码（401 或 200）
     * @param resultCode 业务码与提示文案
     * @throws Exception 写响应流失败时抛出
     */
    private void writeError(HttpServletResponse response, int httpStatus, ResultCode resultCode)
            throws Exception {
        response.setStatus(httpStatus);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), R.fail(resultCode));
    }
}
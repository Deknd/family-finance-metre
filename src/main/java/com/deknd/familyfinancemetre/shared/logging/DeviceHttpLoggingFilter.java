package com.deknd.familyfinancemetre.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DeviceHttpLoggingFilter extends OncePerRequestFilter {

	private static final String DEVICE_API_PREFIX = "/api/v1/device/";
	private static final String HTTP_REQUEST_RECEIVED_EVENT = "http_request_received";
	private static final String HTTP_REQUEST_FINISHED_EVENT = "http_request_finished";

	/**
	 * Пропускает логирование для запросов вне device API.
	 *
	 * @param request входящий HTTP-запрос
	 * @return {@code true}, если фильтр не должен обрабатывать запрос
	 */
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith(DEVICE_API_PREFIX);
	}

	/**
	 * Создает correlation id для device-запроса, логирует начало и итог обработки, затем очищает MDC.
	 *
	 * @param request входящий HTTP-запрос
	 * @param response исходящий HTTP-ответ
	 * @param filterChain цепочка servlet-фильтров
	 * @throws ServletException если цепочка фильтров завершилась servlet-ошибкой
	 * @throws IOException если цепочка фильтров завершилась ошибкой ввода-вывода
	 */
	@Override
	protected void doFilterInternal(
		@NonNull HttpServletRequest request,
		@NonNull HttpServletResponse response,
		@NonNull FilterChain filterChain
	) throws ServletException, IOException {
		String correlationId = UUID.randomUUID().toString();
		long startedAt = System.nanoTime();
		MDC.put(LogFields.CORRELATION_ID, correlationId);
		try {
			log.atInfo()
				.addKeyValue(LogFields.EVENT, HTTP_REQUEST_RECEIVED_EVENT)
				.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
				.addKeyValue(LogFields.RESULT, LogValues.STARTED_RESULT)
				.addKeyValue(LogFields.PATH, request.getRequestURI())
				.addKeyValue(LogFields.HTTP_METHOD, request.getMethod())
				.log("Device HTTP request received");

			filterChain.doFilter(request, response);

			log.atInfo()
				.addKeyValue(LogFields.EVENT, HTTP_REQUEST_FINISHED_EVENT)
				.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
				.addKeyValue(LogFields.RESULT, resolveResult(response.getStatus()))
				.addKeyValue(LogFields.PATH, request.getRequestURI())
				.addKeyValue(LogFields.HTTP_METHOD, request.getMethod())
				.addKeyValue(LogFields.HTTP_STATUS, response.getStatus())
				.addKeyValue(LogFields.DURATION_MS, resolveDurationMs(startedAt))
				.log("Device HTTP request finished");
		} catch (RuntimeException | ServletException | IOException exception) {
			log.atError()
				.addKeyValue(LogFields.EVENT, HTTP_REQUEST_FINISHED_EVENT)
				.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
				.addKeyValue(LogFields.RESULT, LogValues.FAILED_RESULT)
				.addKeyValue(LogFields.PATH, request.getRequestURI())
				.addKeyValue(LogFields.HTTP_METHOD, request.getMethod())
				.addKeyValue(LogFields.HTTP_STATUS, response.getStatus())
				.addKeyValue(LogFields.DURATION_MS, resolveDurationMs(startedAt))
				.addKeyValue(LogFields.EXCEPTION_CLASS, exception.getClass().getSimpleName())
				.log("Device HTTP request failed", exception);
			throw exception;
		} finally {
			MDC.remove(LogFields.CORRELATION_ID);
		}
	}

	private String resolveResult(int httpStatus) {
		if (httpStatus >= HttpServletResponse.SC_INTERNAL_SERVER_ERROR) {
			return LogValues.FAILED_RESULT;
		}
		if (httpStatus >= HttpServletResponse.SC_BAD_REQUEST) {
			return LogValues.REJECTED_RESULT;
		}
		return LogValues.COMPLETED_RESULT;
	}

	private long resolveDurationMs(long startedAt) {
		return (System.nanoTime() - startedAt) / 1_000_000;
	}
}

package com.deknd.familyfinancemetre.shared.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceHttpLoggingFilterTest {

	private final DeviceHttpLoggingFilter filter = new DeviceHttpLoggingFilter();

	@Test
	@DisplayName("Создает correlation_id для device-запроса и очищает MDC после обработки")
	void deviceRequestGetsCorrelationIdAndClearsMdcAfterProcessing() throws Exception {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/device/dashboard");
		request.addHeader("X-Device-Token", "secret-device-token");
		MockHttpServletResponse response = new MockHttpServletResponse();
		FilterChain filterChain = (servletRequest, servletResponse) -> {
			assertThat(MDC.get(LogFields.CORRELATION_ID)).isNotBlank();
			((HttpServletResponse) servletResponse).setStatus(HttpServletResponse.SC_OK);
		};

		try {
			filter.doFilter(request, response, filterChain);
		} finally {
			detachListAppender(appender);
		}

		assertThat(MDC.get(LogFields.CORRELATION_ID)).isNull();
		assertThat(appender.list)
			.extracting(event -> keyValue(event, LogFields.EVENT))
			.containsExactly("http_request_received", "http_request_finished");
		assertThat(appender.list.get(1))
			.satisfies(event -> {
				assertThat(keyValue(event, LogFields.RESULT)).isEqualTo(LogValues.COMPLETED_RESULT);
				assertThat(keyValue(event, LogFields.HTTP_STATUS)).isEqualTo(HttpServletResponse.SC_OK);
				assertThat(keyValue(event, LogFields.DURATION_MS)).isInstanceOf(Long.class);
			});
		assertThat(appender.list)
			.extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch(message -> message.contains("secret-device-token"));
	}

	@Test
	@DisplayName("Не логирует и не создает MDC для запросов вне device API")
	void nonDeviceRequestIsNotLogged() throws Exception {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
		MockHttpServletResponse response = new MockHttpServletResponse();
		FilterChain filterChain = (servletRequest, servletResponse) -> {
		};

		try {
			filter.doFilter(request, response, filterChain);
		} finally {
			detachListAppender(appender);
		}

		assertThat(MDC.get(LogFields.CORRELATION_ID)).isNull();
		assertThat(appender.list).isEmpty();
	}

	private ListAppender<ILoggingEvent> attachListAppender() {
		Logger logger = (Logger) LoggerFactory.getLogger(DeviceHttpLoggingFilter.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		return appender;
	}

	private void detachListAppender(ListAppender<ILoggingEvent> appender) {
		Logger logger = (Logger) LoggerFactory.getLogger(DeviceHttpLoggingFilter.class);
		logger.detachAppender(appender);
	}

	private Object keyValue(ILoggingEvent event, String key) {
		return List.copyOf(event.getKeyValuePairs()).stream()
			.filter(keyValuePair -> keyValuePair.key.equals(key))
			.findFirst()
			.map(keyValuePair -> keyValuePair.value)
			.orElse(null);
	}
}

package com.deknd.familyfinancemetre.shared.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.deknd.familyfinancemetre.core.device.entity.DeviceEntity;
import com.deknd.familyfinancemetre.core.device.repository.DeviceRepository;
import com.deknd.familyfinancemetre.core.family.entity.FamilyEntity;
import com.deknd.familyfinancemetre.shared.logging.LogFields;
import com.deknd.familyfinancemetre.shared.logging.LogValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class DeviceAuthenticationProviderLoggingTest {

	private static final UUID DEVICE_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
	private static final UUID FAMILY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
	private static final String RAW_TOKEN = "local-device-token-family-001";

	private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
	private final DeviceTokenHasher deviceTokenHasher = new DeviceTokenHasher();
	private final DeviceAuthenticationProvider provider = new DeviceAuthenticationProvider(
		objectProvider(deviceRepository),
		deviceTokenHasher
	);

	@Test
	@DisplayName("Логирует безопасные идентификаторы при успешной аутентификации устройства")
	void successfulAuthenticationLogsSafeTechnicalIdentifiers() {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		DeviceEntity device = device();
		given(deviceRepository.findByDeviceTokenHashAndStatus(
			deviceTokenHasher.hash(RAW_TOKEN),
			com.deknd.familyfinancemetre.core.device.enums.DeviceStatus.ACTIVE
		)).willReturn(Optional.of(device));

		try {
			provider.authenticate(new DeviceAuthenticationToken(RAW_TOKEN));
		} finally {
			detachListAppender(appender);
		}

		assertThat(appender.list).singleElement()
			.satisfies(event -> {
				assertThat(keyValue(event, LogFields.EVENT)).isEqualTo("device_auth_succeeded");
				assertThat(keyValue(event, LogFields.RESULT)).isEqualTo(LogValues.AUTHENTICATED_RESULT);
				assertThat(keyValue(event, LogFields.DEVICE_ID)).isEqualTo(DEVICE_ID);
				assertThat(keyValue(event, LogFields.FAMILY_ID)).isEqualTo(FAMILY_ID);
			});
		assertThat(appender.list)
			.extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch(message -> message.contains(RAW_TOKEN));
	}

	@Test
	@DisplayName("Логирует отказ без токена и hash при невалидной аутентификации устройства")
	void rejectedAuthenticationDoesNotLogTokenOrHash() {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		String tokenHash = deviceTokenHasher.hash(RAW_TOKEN);
		given(deviceRepository.findByDeviceTokenHashAndStatus(
			tokenHash,
			com.deknd.familyfinancemetre.core.device.enums.DeviceStatus.ACTIVE
		)).willReturn(Optional.empty());

		try {
			assertThatThrownBy(() -> provider.authenticate(new DeviceAuthenticationToken(RAW_TOKEN)))
				.isInstanceOf(HeaderAuthenticationException.class);
		} finally {
			detachListAppender(appender);
		}

		assertThat(appender.list).singleElement()
			.satisfies(event -> {
				assertThat(keyValue(event, LogFields.EVENT)).isEqualTo("device_auth_rejected");
				assertThat(keyValue(event, LogFields.RESULT)).isEqualTo(LogValues.UNAUTHORIZED_RESULT);
				assertThat(keyValue(event, LogFields.ERROR_CODE)).isEqualTo("INVALID_DEVICE_TOKEN");
			});
		assertThat(appender.list)
			.extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch(message -> message.contains(RAW_TOKEN) || message.contains(tokenHash));
	}

	private DeviceEntity device() {
		FamilyEntity family = new FamilyEntity();
		family.setId(FAMILY_ID);
		DeviceEntity device = new DeviceEntity();
		device.setId(DEVICE_ID);
		device.setFamily(family);
		return device;
	}

	private ObjectProvider<DeviceRepository> objectProvider(DeviceRepository repository) {
		return new ObjectProvider<>() {

			@Override
			public DeviceRepository getIfAvailable() {
				return repository;
			}
		};
	}

	private ListAppender<ILoggingEvent> attachListAppender() {
		Logger logger = (Logger) LoggerFactory.getLogger(DeviceAuthenticationProvider.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		return appender;
	}

	private void detachListAppender(ListAppender<ILoggingEvent> appender) {
		Logger logger = (Logger) LoggerFactory.getLogger(DeviceAuthenticationProvider.class);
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

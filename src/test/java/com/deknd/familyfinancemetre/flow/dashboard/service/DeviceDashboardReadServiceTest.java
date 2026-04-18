package com.deknd.familyfinancemetre.flow.dashboard.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.deknd.familyfinancemetre.flow.dashboard.dto.DeviceDashboardResponse;
import com.deknd.familyfinancemetre.core.device.entity.DeviceEntity;
import com.deknd.familyfinancemetre.core.snapshot.entity.FamilyDashboardSnapshotEntity;
import com.deknd.familyfinancemetre.core.family.entity.FamilyEntity;
import com.deknd.familyfinancemetre.core.snapshot.enums.DashboardStatus;
import com.deknd.familyfinancemetre.flow.dashboard.exception.DashboardNotReadyException;
import com.deknd.familyfinancemetre.core.device.repository.DeviceRepository;
import com.deknd.familyfinancemetre.core.snapshot.repository.FamilyDashboardSnapshotRepository;
import com.deknd.familyfinancemetre.shared.logging.LogFields;
import com.deknd.familyfinancemetre.shared.logging.LogValues;
import com.deknd.familyfinancemetre.shared.security.principal.DevicePrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DeviceDashboardReadServiceTest {

	private static final UUID DEVICE_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
	private static final UUID FAMILY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
	private static final Clock FIXED_CLOCK = Clock.fixed(
		OffsetDateTime.parse("2026-03-22T07:20:00Z").toInstant(),
		ZoneOffset.UTC
	);

	@Mock
	private FamilyDashboardSnapshotRepository familyDashboardSnapshotRepository;

	@Mock
	private DeviceRepository deviceRepository;

	@Mock
	private Clock clock;

	@InjectMocks
	private DeviceDashboardReadService deviceDashboardReadService;

	@Test
	@DisplayName("Возвращает готовый payload dashboard и обновляет время последнего успешного запроса устройства")
	void readDashboardReturnsMappedDashboardPayloadAndUpdatesDeviceLastSeenAt() {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		DevicePrincipal devicePrincipal = new DevicePrincipal(DEVICE_ID, FAMILY_ID, "Kitchen display");
		DeviceEntity device = new DeviceEntity();
		FamilyDashboardSnapshotEntity snapshot = new FamilyDashboardSnapshotEntity();
		snapshot.setFamily(family("Asia/Yekaterinburg", "RUB"));
		snapshot.setStatus(DashboardStatus.WARNING);
		snapshot.setStatusText("Внимание");
		snapshot.setStatusReason("Подушка ниже комфортной зоны");
		snapshot.setMonthlyIncome(210000);
		snapshot.setMonthlyExpenses(90000);
		snapshot.setCreditLoadPercent(new BigDecimal("27.00"));
		snapshot.setEmergencyFundMonths(new BigDecimal("2.00"));
		snapshot.setCalculatedAt(OffsetDateTime.parse("2026-03-22T07:15:30Z"));

		given(familyDashboardSnapshotRepository.findFirstByFamilyIdOrderByPeriodYearDescPeriodMonthDesc(FAMILY_ID))
			.willReturn(Optional.of(snapshot));
		given(deviceRepository.findById(DEVICE_ID)).willReturn(Optional.of(device));
		given(clock.instant()).willReturn(FIXED_CLOCK.instant());
		given(clock.getZone()).willReturn(FIXED_CLOCK.getZone());

		DeviceDashboardResponse response;
		try {
			response = deviceDashboardReadService.readDashboard(devicePrincipal);
		} finally {
			detachListAppender(appender);
		}

		assertThat(response.generatedAt()).isEqualTo(OffsetDateTime.parse("2026-03-22T12:15:30+05:00"));
		assertThat(response.deviceId()).isEqualTo(DEVICE_ID.toString());
		assertThat(response.familyId()).isEqualTo(FAMILY_ID.toString());
		assertThat(response.status()).isEqualTo("warning");
		assertThat(response.statusText()).isEqualTo("Внимание");
		assertThat(response.statusReason()).isEqualTo("Подушка ниже комфортной зоны");
		assertThat(response.metrics()).isEqualTo(new DeviceDashboardResponse.Metrics(
			210000,
			90000,
			new BigDecimal("27.00"),
			new BigDecimal("2.00")
		));
		assertThat(response.display()).isEqualTo(new DeviceDashboardResponse.Display("RUB", "22.03 12:15"));
		assertThat(device.getLastSeenAt()).isEqualTo(OffsetDateTime.now(FIXED_CLOCK));
		assertThat(appender.list).singleElement()
			.satisfies(event -> {
				assertThat(keyValue(event, LogFields.EVENT)).isEqualTo("device_dashboard_served");
				assertThat(keyValue(event, LogFields.RESULT)).isEqualTo(LogValues.COMPLETED_RESULT);
				assertThat(keyValue(event, LogFields.DEVICE_ID)).isEqualTo(DEVICE_ID);
				assertThat(keyValue(event, LogFields.FAMILY_ID)).isEqualTo(FAMILY_ID);
				assertThat(keyValue(event, LogFields.DASHBOARD_STATUS)).isEqualTo("warning");
			});
		assertThat(appender.list)
			.extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch(message -> message.contains("210000")
				|| message.contains("90000")
				|| message.contains("Внимание")
				|| message.contains("Подушка ниже комфортной зоны"));
	}

	@Test
	@DisplayName("Не обновляет last seen и бросает доменную ошибку, если для семьи еще нет dashboard snapshot")
	void readDashboardThrowsWhenFamilySnapshotDoesNotExist() {
		ListAppender<ILoggingEvent> appender = attachListAppender();
		DevicePrincipal devicePrincipal = new DevicePrincipal(DEVICE_ID, FAMILY_ID, "Kitchen display");

		given(familyDashboardSnapshotRepository.findFirstByFamilyIdOrderByPeriodYearDescPeriodMonthDesc(FAMILY_ID))
			.willReturn(Optional.empty());

		try {
			assertThatThrownBy(() -> deviceDashboardReadService.readDashboard(devicePrincipal))
				.isInstanceOf(DashboardNotReadyException.class)
				.hasMessage(DashboardNotReadyException.ERROR_MESSAGE);
		} finally {
			detachListAppender(appender);
		}

		verifyNoInteractions(deviceRepository, clock);
		assertThat(appender.list).singleElement()
			.satisfies(event -> {
				assertThat(keyValue(event, LogFields.EVENT)).isEqualTo("device_dashboard_rejected");
				assertThat(keyValue(event, LogFields.RESULT)).isEqualTo(LogValues.NOT_READY_RESULT);
				assertThat(keyValue(event, LogFields.ERROR_CODE)).isEqualTo(DashboardNotReadyException.ERROR_CODE);
				assertThat(keyValue(event, LogFields.DEVICE_ID)).isEqualTo(DEVICE_ID);
				assertThat(keyValue(event, LogFields.FAMILY_ID)).isEqualTo(FAMILY_ID);
			});
	}

	@Test
	@DisplayName("Бросает ошибку, если аутентифицированное устройство отсутствует в базе")
	void readDashboardThrowsWhenAuthenticatedDeviceDoesNotExist() {
		DevicePrincipal devicePrincipal = new DevicePrincipal(DEVICE_ID, FAMILY_ID, "Kitchen display");
		FamilyDashboardSnapshotEntity snapshot = new FamilyDashboardSnapshotEntity();
		snapshot.setFamily(family("Europe/Moscow", "RUB"));
		snapshot.setStatus(DashboardStatus.NORMAL);
		snapshot.setStatusText("Норма");
		snapshot.setStatusReason("Показатели в пределах нормы");
		snapshot.setMonthlyIncome(100000);
		snapshot.setMonthlyExpenses(50000);
		snapshot.setCreditLoadPercent(new BigDecimal("10.00"));
		snapshot.setEmergencyFundMonths(new BigDecimal("4.00"));
		snapshot.setCalculatedAt(OffsetDateTime.parse("2026-03-22T07:15:30Z"));

		given(familyDashboardSnapshotRepository.findFirstByFamilyIdOrderByPeriodYearDescPeriodMonthDesc(FAMILY_ID))
			.willReturn(Optional.of(snapshot));
		given(deviceRepository.findById(DEVICE_ID)).willReturn(Optional.empty());

		assertThatThrownBy(() -> deviceDashboardReadService.readDashboard(devicePrincipal))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("Authenticated device is missing: " + DEVICE_ID);

		verify(deviceRepository).findById(DEVICE_ID);
		verifyNoInteractions(clock);
	}

	private FamilyEntity family(String timezone, String currencyCode) {
		FamilyEntity family = new FamilyEntity();
		family.setId(FAMILY_ID);
		family.setTimezone(timezone);
		family.setCurrencyCode(currencyCode);
		return family;
	}

	private ListAppender<ILoggingEvent> attachListAppender() {
		Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(DeviceDashboardReadService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		return appender;
	}

	private void detachListAppender(ListAppender<ILoggingEvent> appender) {
		Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(DeviceDashboardReadService.class);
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



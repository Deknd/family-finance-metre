package com.deknd.familyfinancemetre.flow.dashboard.service;

import com.deknd.familyfinancemetre.flow.dashboard.dto.DeviceDashboardResponse;
import com.deknd.familyfinancemetre.core.device.entity.DeviceEntity;
import com.deknd.familyfinancemetre.core.snapshot.entity.FamilyDashboardSnapshotEntity;
import com.deknd.familyfinancemetre.flow.dashboard.exception.DashboardNotReadyException;
import com.deknd.familyfinancemetre.core.device.repository.DeviceRepository;
import com.deknd.familyfinancemetre.core.snapshot.repository.FamilyDashboardSnapshotRepository;
import com.deknd.familyfinancemetre.shared.logging.LogFields;
import com.deknd.familyfinancemetre.shared.logging.LogValues;
import com.deknd.familyfinancemetre.shared.security.principal.DevicePrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class DeviceDashboardReadService {

	private static final DateTimeFormatter UPDATED_AT_LABEL_FORMATTER = DateTimeFormatter.ofPattern("dd.MM HH:mm");
	private static final String DEVICE_DASHBOARD_REJECTED_EVENT = "device_dashboard_rejected";
	private static final String DEVICE_DASHBOARD_SERVED_EVENT = "device_dashboard_served";

	private final FamilyDashboardSnapshotRepository familyDashboardSnapshotRepository;
	private final DeviceRepository deviceRepository;
	private final Clock clock;

	/**
	 * Возвращает готовый dashboard для физического устройства по данным уже аутентифицированного устройства.
	 *
	 * @param devicePrincipal аутентифицированное устройство с идентификатором семьи
	 * @return готовый payload dashboard для экрана устройства
	 * @throws DashboardNotReadyException если для семьи еще не рассчитан ни один dashboard snapshot
	 */
	@Transactional
	public DeviceDashboardResponse readDashboard(DevicePrincipal devicePrincipal) {
		FamilyDashboardSnapshotEntity snapshot = familyDashboardSnapshotRepository
			.findFirstByFamilyIdOrderByPeriodYearDescPeriodMonthDesc(devicePrincipal.familyId())
			.orElseThrow(() -> {
				logDashboardNotReady(devicePrincipal);
				return new DashboardNotReadyException();
			});
		DeviceEntity device = findDevice(devicePrincipal.deviceId());

		ZoneId familyZoneId = ZoneId.of(snapshot.getFamily().getTimezone());
		OffsetDateTime generatedAt = snapshot.getCalculatedAt()
			.atZoneSameInstant(familyZoneId)
			.toOffsetDateTime();
		device.setLastSeenAt(OffsetDateTime.now(clock));

		log.atInfo()
			.addKeyValue(LogFields.EVENT, DEVICE_DASHBOARD_SERVED_EVENT)
			.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
			.addKeyValue(LogFields.RESULT, LogValues.COMPLETED_RESULT)
			.addKeyValue(LogFields.DEVICE_ID, devicePrincipal.deviceId())
			.addKeyValue(LogFields.FAMILY_ID, devicePrincipal.familyId())
			.addKeyValue(LogFields.DASHBOARD_STATUS, snapshot.getStatus().getDatabaseValue())
			.log("Device dashboard served");

		return new DeviceDashboardResponse(
			generatedAt,
			devicePrincipal.deviceId().toString(),
			devicePrincipal.familyId().toString(),
			snapshot.getStatus().getDatabaseValue(),
			snapshot.getStatusText(),
			snapshot.getStatusReason(),
			new DeviceDashboardResponse.Metrics(
				snapshot.getMonthlyIncome(),
				snapshot.getMonthlyExpenses(),
				snapshot.getCreditLoadPercent(),
				snapshot.getEmergencyFundMonths()
			),
			new DeviceDashboardResponse.Display(
				snapshot.getFamily().getCurrencyCode(),
				generatedAt.format(UPDATED_AT_LABEL_FORMATTER)
			)
		);
	}

	private DeviceEntity findDevice(UUID deviceId) {
		return deviceRepository.findById(deviceId)
			.orElseThrow(() -> new IllegalStateException("Authenticated device is missing: " + deviceId));
	}

	private void logDashboardNotReady(DevicePrincipal devicePrincipal) {
		log.atWarn()
			.addKeyValue(LogFields.EVENT, DEVICE_DASHBOARD_REJECTED_EVENT)
			.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
			.addKeyValue(LogFields.RESULT, LogValues.NOT_READY_RESULT)
			.addKeyValue(LogFields.DEVICE_ID, devicePrincipal.deviceId())
			.addKeyValue(LogFields.FAMILY_ID, devicePrincipal.familyId())
			.addKeyValue(LogFields.ERROR_CODE, DashboardNotReadyException.ERROR_CODE)
			.addKeyValue(LogFields.HTTP_STATUS, HttpStatus.NOT_FOUND.value())
			.log("Device dashboard is not ready");
	}
}



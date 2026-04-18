package com.deknd.familyfinancemetre.shared.security;

import com.deknd.familyfinancemetre.core.device.entity.DeviceEntity;
import com.deknd.familyfinancemetre.core.device.enums.DeviceStatus;
import com.deknd.familyfinancemetre.core.device.repository.DeviceRepository;
import com.deknd.familyfinancemetre.shared.logging.LogFields;
import com.deknd.familyfinancemetre.shared.logging.LogValues;
import com.deknd.familyfinancemetre.shared.security.principal.DevicePrincipal;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class DeviceAuthenticationProvider implements AuthenticationProvider {

	private static final String INVALID_DEVICE_TOKEN_CODE = "INVALID_DEVICE_TOKEN";
	private static final String INVALID_DEVICE_TOKEN_MESSAGE = "Device token is invalid";
	private static final String DEVICE_AUTH_REJECTED_EVENT = "device_auth_rejected";
	private static final String DEVICE_AUTH_SUCCEEDED_EVENT = "device_auth_succeeded";

	private final DeviceRepository deviceRepository;
	private final DeviceTokenHasher deviceTokenHasher;

	public DeviceAuthenticationProvider(
		ObjectProvider<DeviceRepository> deviceRepositoryProvider,
		DeviceTokenHasher deviceTokenHasher
	) {
		this.deviceRepository = deviceRepositoryProvider.getIfAvailable();
		this.deviceTokenHasher = deviceTokenHasher;
	}

	/**
	 * Проверяет токен физического устройства и возвращает аутентификацию с device principal.
	 *
	 * @param authentication аутентификация с сырым токеном устройства
	 * @return аутентификация с principal устройства
	 * @throws AuthenticationException если токен отсутствует, невалиден или устройство не активно
	 */
	@Override
	public Authentication authenticate(Authentication authentication) throws AuthenticationException {
		String rawToken = (String) authentication.getCredentials();
		if (rawToken == null || rawToken.isBlank()) {
			logAuthenticationRejected();
			throw new HeaderAuthenticationException(INVALID_DEVICE_TOKEN_CODE, INVALID_DEVICE_TOKEN_MESSAGE);
		}
		if (deviceRepository == null) {
			logAuthenticationRejected();
			throw new HeaderAuthenticationException(INVALID_DEVICE_TOKEN_CODE, INVALID_DEVICE_TOKEN_MESSAGE);
		}

		String tokenHash = deviceTokenHasher.hash(rawToken);
		DeviceEntity device = deviceRepository.findByDeviceTokenHashAndStatus(tokenHash, DeviceStatus.ACTIVE)
			.orElseThrow(() -> {
				logAuthenticationRejected();
				return new HeaderAuthenticationException(INVALID_DEVICE_TOKEN_CODE, INVALID_DEVICE_TOKEN_MESSAGE);
			});

		log.atInfo()
			.addKeyValue(LogFields.EVENT, DEVICE_AUTH_SUCCEEDED_EVENT)
			.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
			.addKeyValue(LogFields.RESULT, LogValues.AUTHENTICATED_RESULT)
			.addKeyValue(LogFields.DEVICE_ID, device.getId())
			.addKeyValue(LogFields.FAMILY_ID, device.getFamily().getId())
			.log("Device authentication succeeded");

		return new DeviceAuthenticationToken(new DevicePrincipal(
			device.getId(),
			device.getFamily().getId(),
			device.getName()
		));
	}

	/**
	 * Проверяет, поддерживает ли provider указанный тип device-аутентификации.
	 *
	 * @param authentication тип аутентификации
	 * @return {@code true}, если тип поддерживается
	 */
	@Override
	public boolean supports(@NonNull Class<?> authentication) {
		return DeviceAuthenticationToken.class.isAssignableFrom(authentication);
	}

	private void logAuthenticationRejected() {
		log.atWarn()
			.addKeyValue(LogFields.EVENT, DEVICE_AUTH_REJECTED_EVENT)
			.addKeyValue(LogFields.FLOW, LogValues.DEVICE_TO_SERVER_FLOW)
			.addKeyValue(LogFields.RESULT, LogValues.UNAUTHORIZED_RESULT)
			.addKeyValue(LogFields.ERROR_CODE, INVALID_DEVICE_TOKEN_CODE)
			.log("Device authentication rejected");
	}
}



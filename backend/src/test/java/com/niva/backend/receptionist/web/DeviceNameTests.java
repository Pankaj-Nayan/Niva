package com.niva.backend.receptionist.web;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceNameTests {

	@ParameterizedTest
	@CsvSource(delimiter = '|', nullValues = "null", textBlock = """
			Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 Chrome/140.0 Mobile Safari/537.36 | Android, Chrome
			Mozilla/5.0 (Linux; Android 13; SM-A135F) SamsungBrowser/27.0 Chrome/125.0 Mobile Safari/537.36 | Android, Samsung Internet
			Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) CriOS/140.0 Mobile Safari/604.1 | iPhone, Chrome
			Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/140.0 Safari/537.36 Edg/140.0 | Windows, Edge
			something <script> | ?, ?
			null | ?, ?
			""")
	void tellsDeviceAndBrowser(String userAgent, String expected) {
		assertThat(DeviceName.of(userAgent)).isEqualTo(expected);
	}

}

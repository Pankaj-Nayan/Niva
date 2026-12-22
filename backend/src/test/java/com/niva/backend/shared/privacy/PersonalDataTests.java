package com.niva.backend.shared.privacy;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A record's generated {@code toString} prints every component, so one careless log statement
 * would leak it. Entities have no generated {@code toString}.
 */
class PersonalDataTests {

	private static final String SECRET = "SENTINEL";

	private static final LocalDate SECRET_DATE = LocalDate.of(1901, 2, 3);

	static Stream<Class<?>> recordsWithPersonalData() {
		return new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
			.importPackages("com.niva.backend")
			.stream()
			.filter(JavaClass::isRecord)
			.<Class<?>>map(JavaClass::reflect)
			.filter(type -> Arrays.stream(type.getRecordComponents())
				.anyMatch(component -> component.isAnnotationPresent(PersonalData.class)));
	}

	@ParameterizedTest
	@MethodSource("recordsWithPersonalData")
	void toStringHidesPersonalData(Class<?> type) throws Exception {
		List<RecordComponent> components = List.of(type.getRecordComponents());
		Constructor<?> constructor = type
			.getDeclaredConstructor(components.stream().map(RecordComponent::getType).toArray(Class<?>[]::new));
		constructor.setAccessible(true);
		Object instance = constructor
			.newInstance(components.stream().map(component -> sample(component.getType())).toArray());
		assertThat(instance.toString()).doesNotContain(SECRET, SECRET_DATE.toString());
	}

	private static Object sample(Class<?> type) {
		if (type == String.class) {
			return SECRET;
		}
		if (type == LocalDate.class) {
			return SECRET_DATE;
		}
		if (type == boolean.class) {
			return false;
		}
		return type.isPrimitive() ? 0 : null;
	}

}

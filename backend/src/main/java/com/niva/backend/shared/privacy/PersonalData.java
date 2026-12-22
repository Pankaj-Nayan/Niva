package com.niva.backend.shared.privacy;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field that identifies a person or says something about their health. Such values must
 * not be logged, put into URLs or exception messages, or copied where they aren't needed. A record
 * with marked components must override {@code toString}; {@code PersonalDataTests} checks it.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.FIELD, ElementType.RECORD_COMPONENT })
public @interface PersonalData {

}

package com.niva.backend.shared.privacy;

/**
 * What staff see of a phone number until they reveal it: the last four digits. Enough to tell two patients apart
 * and to check a number the caller says, not enough to call it.
 */
public final class Masks {

	private static final int SHOWN = 4;

	private static final char HIDDEN = '•';

	private Masks() {
	}

	public static String phone(String phone) {
		if (phone == null) {
			return null;
		}
		long digits = phone.chars().filter(Character::isDigit).count();
		long toHide = Math.max(digits - SHOWN, 0);
		StringBuilder masked = new StringBuilder(phone.length());
		for (char c : phone.toCharArray()) {
			if (Character.isDigit(c) && toHide > 0) {
				masked.append(HIDDEN);
				toHide--;
			}
			else {
				masked.append(c);
			}
		}
		return (digits <= SHOWN) ? "•".repeat(Math.max(phone.length(), SHOWN)) : masked.toString();
	}

}

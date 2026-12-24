package com.niva.backend.blood;

/** ABO group and RhD type. Callers search for the group the doctor asked for; Niva doesn't match others. */
public enum BloodGroup {

	A_POSITIVE, A_NEGATIVE, B_POSITIVE, B_NEGATIVE, AB_POSITIVE, AB_NEGATIVE, O_POSITIVE, O_NEGATIVE

}

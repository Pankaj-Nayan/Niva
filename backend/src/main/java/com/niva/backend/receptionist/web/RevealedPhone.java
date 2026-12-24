package com.niva.backend.receptionist.web;

import com.niva.backend.shared.privacy.PersonalData;

record RevealedPhone(@PersonalData String phone) {

	@Override
	public String toString() {
		return "RevealedPhone[***]";
	}

}

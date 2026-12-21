package com.niva.backend.identity.application;

import java.util.UUID;

import com.niva.backend.identity.application.IdentityExceptions.UserNotFoundException;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

	private final UserRepository users;

	UserService(UserRepository users) {
		this.users = users;
	}

	@Transactional(readOnly = true)
	public User getById(UUID id) {
		return this.users.findById(id).orElseThrow(UserNotFoundException::new);
	}

}

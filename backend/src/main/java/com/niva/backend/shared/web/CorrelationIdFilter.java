package com.niva.backend.shared.web;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id that appears in all its log lines, in the response and in calls to
 * other services. A well-formed id from the caller is kept, so one id follows a request through
 * all of them.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Correlation-Id";

	private static final String MDC_KEY = "correlationId";

	/** Strict, because the value ends up in logs. */
	private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{8,64}");

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String received = request.getHeader(HEADER);
		String id = (received != null && VALID.matcher(received).matches()) ? received : UUID.randomUUID().toString();
		response.setHeader(HEADER, id);
		try (MDC.MDCCloseable ignored = MDC.putCloseable(MDC_KEY, id)) {
			chain.doFilter(request, response);
		}
	}

	/** The id of the current request, or null outside of one. */
	public static String current() {
		return MDC.get(MDC_KEY);
	}

}

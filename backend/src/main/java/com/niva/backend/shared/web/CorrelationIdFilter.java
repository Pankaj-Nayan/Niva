package com.niva.backend.shared.web;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id that appears in all its log lines, in the response and in calls to
 * other services. A well-formed id from the caller is kept, so one id follows a request through
 * all of them. Also logs one line per API request, without the query string.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Correlation-Id";

	private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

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
			long start = System.nanoTime();
			try {
				chain.doFilter(request, response);
			}
			finally {
				if (request.getRequestURI().startsWith("/api/")) {
					logRequest(request, response, (System.nanoTime() - start) / 1_000_000);
				}
			}
		}
	}

	private static void logRequest(HttpServletRequest request, HttpServletResponse response, long millis) {
		log.atInfo()
			.addKeyValue("http.request.method", request.getMethod())
			.addKeyValue("url.path", request.getRequestURI())
			.addKeyValue("http.response.status_code", response.getStatus())
			.addKeyValue("durationMs", millis)
			.log("{} {} {} in {} ms", request.getMethod(), request.getRequestURI(), response.getStatus(), millis);
	}

	/** The id of the current request, or null outside of one. */
	public static String current() {
		return MDC.get(MDC_KEY);
	}

}

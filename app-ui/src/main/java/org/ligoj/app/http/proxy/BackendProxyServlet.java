/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.UnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.LoggerFactory;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.client.Response;
import org.eclipse.jetty.ee11.proxy.AsyncMiddleManServlet;
import org.eclipse.jetty.http.HttpField;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpHeaderValue;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reverse proxy for business server.
 */
@Slf4j
public class BackendProxyServlet extends AsyncMiddleManServlet {

	/**
	 * Header forwarded to back-end and containing the principal username or declared API user that will be checked on
	 * the other side.
	 */
	static final String HEADER_USER = "SM_UniversalID".toUpperCase();

	/**
	 * API request header asking for the roles stored in the database only.
	 */
	private static final String LOCAL_ROLES_HEADER = "x-api-local-roles";

	private static final String COOKIE_JEE = "JSessionID".toUpperCase();

	private static final String HEADER_COOKIE = "cookie";

	/**
	 * Headers will not be forwarded from the back-end.
	 */
	private static final String[] IGNORE_RESPONSE_HEADERS = {"expires", "x-content-type-options", "server",
			"visited", "date", "x-frame-options", "x-xss-protection", "pragma", "cache-control"};

	/**
	 * Header will be ignored when the value starts with the
	 */
	private static final Map<String, String> IGNORE_RESPONSE_HEADER_VALUE = Map.of("set-cookie", COOKIE_JEE);

	/**
	 * Managed plain page error.
	 */
	private static final Map<Integer, Integer> MANAGED_PLAIN_ERROR = Map.of(
			HttpServletResponse.SC_NOT_FOUND, HttpServletResponse.SC_NOT_FOUND,
			HttpServletResponse.SC_METHOD_NOT_ALLOWED, HttpServletResponse.SC_NOT_FOUND,
			HttpServletResponse.SC_FORBIDDEN, HttpServletResponse.SC_FORBIDDEN,
			HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			HttpServletResponse.SC_BAD_REQUEST, HttpServletResponse.SC_BAD_REQUEST,
			HttpServletResponse.SC_SERVICE_UNAVAILABLE, HttpServletResponse.SC_SERVICE_UNAVAILABLE);

	/**
	 * SID
	 */
	private static final long serialVersionUID = -3387356144222298075L;

	/**
	 * Request attribute holding the {@link System#nanoTime()} when the proxy received a bench request.
	 */
	static final String BENCH_START = "ligoj.bench.start";

	/**
	 * Request path of the bench, after the context path.
	 */
	private static final String BENCH_PATH = "/rest/system/bench/";

	/**
	 * Header carrying the UI security facts to the API, on the score path only.
	 */
	static final String UI_FACTS = "X-Ligoj-Ui-Facts";

	/**
	 * Security score path, relative to the context.
	 */
	static final String SCORE_PATH = "/rest/system/security/score";

	/**
	 * UI security facts known at startup, <code>null</code> when not sent by this proxy.
	 */
	private String uiFacts; // NOSONAR - Initialized once, from #init()

	/**
	 * Target backend's endpoint.
	 */
	private String proxyTo; // NOSONAR - Initialized once, from #init()

	/**
	 * Prefix activating this backend
	 */
	private String prefix; // NOSONAR - Initialized once, from #init()

	/**
	 * Name of query parameter containing the API key
	 */
	private String apiKeyParameter; // NOSONAR - Initialized once, from #init()

	/**
	 * Name of query parameter containing the API username.
	 */
	private String apiUserParameter; // NOSONAR - Initialized once, from #init()

	/**
	 * Name of header containing the API username.
	 */
	private String apiUserHeader; // NOSONAR - Initialized once, from #init()

	/**
	 * Name of header containing the API key.
	 */
	private String apiKeyHeader; // NOSONAR - Initialized once, from #init()

	/**
	 * Pattern capturing the API key to filter.
	 */
	private Pattern apiKeyCleanPattern; // NOSONAR - Initialized once, from #init()

	/**
	 * Pattern capturing the API user to filter.
	 */
	private Pattern apiUserCleanPattern; // NOSONAR - Initialized once, from #init()
	/**
	 * `Access-Control-Allow-Origin` value of response from this route.
	 */
	private String corsOrigin; // NOSONAR - Initialized once, from #init()

	/**
	 * `Vary` value of response from this route.
	 */
	private String corsVary; // NOSONAR - Initialized once, from #init()

	/**
	 * Username attribute extracted from the OAuth2 principal details when available
	 */
	private String usernameOAuth2Attribute;

	private void addHeader(final Request proxyRequest, final String name, final String value) {
		proxyRequest.headers(headers -> headers.add(name, value));
	}

	@Override
	protected void addProxyHeaders(final HttpServletRequest clientRequest, final Request proxyRequest) {
		super.addProxyHeaders(clientRequest, proxyRequest);
		addUiFacts(clientRequest, proxyRequest);
		var principal = clientRequest.getUserPrincipal();
		if (principal == null) {
			// Forward API user, if defined.
			final var apiUser = getIdData(clientRequest, apiUserParameter, apiUserHeader);
			final var apiKey = getIdData(clientRequest, apiKeyParameter, apiKeyHeader);

			if (StringUtils.isNotBlank(apiUser) && StringUtils.isNotBlank(apiKey)) {
				// When there is an API user,
				addHeader(proxyRequest, HEADER_USER, apiUser);
				addHeader(proxyRequest, apiKeyHeader, apiKey);
			}
		} else {
			final var runAs = RunAs.active(clientRequest);
			if (runAs == null) {
				// Stateful authenticated user
				addHeader(proxyRequest, HEADER_USER, toUsername(principal, usernameOAuth2Attribute));
			} else {
				// Run-as granted in this session: the API authorizes the administrator, then acts as the user
				addHeader(proxyRequest, HEADER_USER, runAs.user());
				addHeader(proxyRequest, RunAs.VIA_USER_HEADER, runAs.by());
			}
			addHeader(proxyRequest, "SM_SESSIONID", clientRequest.getSession(false).getId());
		}

		// Forward all cookies but JSESSIONID.
		final var cookies = StringUtils.trimToNull(Arrays.stream(
						Objects.requireNonNullElse(clientRequest.getHeader(HEADER_COOKIE), "").split(";"))
				.map(String::trim).filter(cookie -> !cookie.split("=")[0].trim().equals(COOKIE_JEE))
				.collect(Collectors.joining("; ")));
		if (cookies != null) {
			addHeader(proxyRequest, HEADER_COOKIE, cookies);
		}
	}

	/**
	 * Never forward the UI facts sent by a client, and add the real ones on the score path only.
	 */
	private void addUiFacts(final HttpServletRequest clientRequest, final Request proxyRequest) {
		proxyRequest.headers(headers -> headers.remove(UI_FACTS));
		if (uiFacts != null
				&& SCORE_PATH.equals(Strings.CS.removeStart(clientRequest.getRequestURI(), clientRequest.getContextPath()))) {
			final var debug = LoggerFactory.getLogger("org.springframework.security").isDebugEnabled()
					|| LoggerFactory.getLogger("org.ligoj.app.http.security").isDebugEnabled()
					|| LoggerFactory.getLogger("org.eclipse.jetty.server.HttpChannel").isDebugEnabled();
			addHeader(proxyRequest, UI_FACTS, uiFacts + ";scheme=" + (clientRequest.isSecure() ? "https" : "http")
					+ ";client=" + (UiSecurityFacts.isLoopback(clientRequest.getRemoteAddr()) ? "loopback" : "remote")
					+ ";debug=" + debug + ";root=" + "root".equals(System.getProperty("user.name")));
		}
	}

	/**
	 * Return the user name the API knows the authenticated user by.
	 *
	 * @param principal The authenticated user.
	 * @param attribute The OAuth2 attribute holding the user name.
	 * @return The user name.
	 */
	static String toUsername(final Principal principal, final String attribute) {
		return principal instanceof OAuth2AuthenticationToken token ? token.getPrincipal().getAttribute(attribute).toString()
				: principal.getName();
	}

	/**
	 * Indicate the request authenticates with an API key and an API user, without a session.
	 */
	private boolean isApiKeyRequest(final HttpServletRequest request) {
		return request.getUserPrincipal() == null
				&& StringUtils.isNotBlank(getIdData(request, apiUserParameter, apiUserHeader))
				&& StringUtils.isNotBlank(getIdData(request, apiKeyParameter, apiKeyHeader));
	}

	private String getIdData(final HttpServletRequest req, final String parameter, final String header) {
		return ObjectUtils.getIfNull(StringUtils.trimToNull(req.getParameter(parameter)),
				StringUtils.trimToNull(req.getHeader(header)));
	}

	/**
	 * Refuse the request of a tab showing another identity than the run-as of the session: a stale tab never acts as
	 * the wrong user. The front end sends the end of the run-as its tab shows, or {@link RunAs#NONE}; a request without
	 * it, such as an API key one, is not checked.
	 */
	@Override
	protected void service(final HttpServletRequest clientRequest, final HttpServletResponse proxyResponse)
			throws ServletException, IOException {
		final var expect = clientRequest.getHeader(RunAs.EXPECT_HEADER);
		if (expect != null) {
			final var runAs = RunAs.active(clientRequest);
			if (!expect.equals(runAs == null ? RunAs.NONE : String.valueOf(runAs.expires()))) {
				proxyResponse.setStatus(HttpServletResponse.SC_CONFLICT);
				if (runAs != null) {
					proxyResponse.setHeader(RunAs.HEADER, String.valueOf(runAs.expires()));
				}
				proxyResponse.setContentType("application/json");
				proxyResponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
				proxyResponse.getWriter().write("{\"code\":\"run-as-changed\"}");
				return;
			}
		}
		super.service(clientRequest, proxyResponse);
	}

	@Override
	protected void onProxyResponseSuccess(final HttpServletRequest clientRequest, final HttpServletResponse proxyResponse, final Response serverResponse) {
		final var plainStatus = needPlainPageErrorStatus(clientRequest, serverResponse.getStatus());
		if (plainStatus == 0) {
			super.onProxyResponseSuccess(clientRequest, proxyResponse, serverResponse);
		} else {
			log.debug("Full HTML non zero mapped status to {}", plainStatus);
			final var asyncContext = clientRequest.getAsyncContext();
			try {
				// Standard 404/... page, abort the original response
				final var dispatcher = getServletContext().getRequestDispatcher("/" + plainStatus + ".html");
				dispatcher.forward(getRoot(clientRequest), proxyResponse);
			} catch (final Exception e) {
				log.error("onProxyResponseSuccess failed", e);
			} finally {
				asyncContext.complete();
			}
		}
	}

	@Override
	protected void onProxyResponseFailure(final HttpServletRequest clientRequest,
			final HttpServletResponse proxyResponse, final Response serverResponse, final Throwable failure) {
		_log.warn("Proxy error", failure);

		if (proxyResponse.isCommitted()) {
			// Parent behavior
			super.onProxyResponseFailure(clientRequest, proxyResponse, serverResponse, failure);
		} else {
			proxyResponse.resetBuffer();
			if (failure instanceof TimeoutException) {
				proxyResponse.setStatus(HttpServletResponse.SC_GATEWAY_TIMEOUT);
			} else {

				// Unavailable business server as JSON response
				proxyResponse.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
				proxyResponse.setContentType("application/json");
				try {
					proxyResponse.getOutputStream()
							.write("{\"code\":\"business-down\"}".getBytes(StandardCharsets.UTF_8));
				} catch (final IOException ioe) {
					_log.warn("Broken proxy stream", ioe);
				}
			}
			proxyResponse.setHeader(HttpHeader.CONNECTION.asString(), HttpHeaderValue.CLOSE.asString());
			if (clientRequest.isAsyncStarted()) {
				clientRequest.getAsyncContext().complete();
			}
		}
	}

	/**
	 * Check, and return the lower value of given parameter.
	 *
	 * @param parameter the expected "init" parameter.
	 * @return the lower value of given parameter.
	 * @throws UnavailableException when required parameter is not defined.
	 */
	protected String getRequiredInitParameter(final String parameter)
			throws UnavailableException {
		final var value = StringUtils.trimToNull(getServletConfig().getInitParameter(parameter));
		if (value == null) {
			throw new UnavailableException("Init parameter '" + parameter + "' is required.");
		}
		return value.toLowerCase(Locale.ENGLISH);
	}


	@Override
	public void init() throws ServletException {
		super.init();
		final var config = getServletConfig();

		// Read "proxy to" end point URL from "Servlet" configuration and system
		this.prefix = getServletContext().getContextPath() + StringUtils.trimToEmpty(config.getInitParameter("prefix"));

		this.usernameOAuth2Attribute = config.getInitParameter("usernameOAuth2Attribute");
		this.uiFacts = StringUtils.trimToNull(config.getInitParameter("uiFacts"));

		// Read API configuration
		this.proxyTo = getRequiredInitParameter("proxyTo");
		this.apiUserParameter = getRequiredInitParameter("apiUserParameter");
		this.apiUserHeader = getRequiredInitParameter("apiUserHeader");
		this.apiKeyParameter = getRequiredInitParameter("apiKeyParameter");
		this.apiKeyHeader = getRequiredInitParameter("apiKeyHeader");
		this.apiKeyCleanPattern = newCleanParameter(apiKeyParameter);
		this.apiUserCleanPattern = newCleanParameter(apiUserParameter);
		this.corsOrigin = getRequiredInitParameter("cors-origin");
		this.corsVary = getRequiredInitParameter("cors-vary");

		_log.info("Proxying {} --> {}", this.prefix, this.proxyTo);
	}

	/**
	 * New pattern detecting a parameter value inside a query.
	 */
	private Pattern newCleanParameter(final String parameter) {
		return Pattern.compile("^((.*&))?" + parameter + "=[a-zA-Z0-9\\-]+(&(.*))?$");
	}

	@Override
	protected String rewriteTarget(final HttpServletRequest request) {
		if (isBenchRequest(request)) {
			// First proxy step: the bench proxy time starts here
			request.setAttribute(BENCH_START, System.nanoTime());
		}
		var path = request.getRequestURI();
		if (!path.startsWith(this.prefix)) {
			// No match
			return null;
		}

		// Append the query string
		path = newPathWithQueryString(request);

		final var proxyUrl = this.proxyTo + path.substring(this.prefix.length());
		try {
			final var rewrittenURI = new URI(proxyUrl).normalize();
			if (validateDestination(rewrittenURI.getHost(), rewrittenURI.getPort())) {
				// It's a valid and up target
				return rewrittenURI.toString();
			}
		} catch (final URISyntaxException x) {
			// Invalid query
			log.info("Invalid URI {} built from path {}", proxyUrl, request.getRequestURI(), x);
		}
		return null;
	}

	/**
	 * Build a complete URI with original query string, but without API key.
	 */
	private String newPathWithQueryString(final HttpServletRequest request) {
		final var path = request.getRequestURI();
		var query = request.getQueryString();

		if (query == null) {
			// No query, return only the path
			return path;
		}
		if (request.getParameter(apiKeyParameter) == null) {
			// No API Key, return an untouched query string
			return path + "?" + query;
		}

		// Don't forward API key as parameter, only as a header
		query = StringUtils
				.trimToNull(removeApiParameter(removeApiParameter(query, apiKeyCleanPattern), apiUserCleanPattern));
		if (query == null) {
			// The new query, without API key is empty
			return path;
		}

		// Return a query without API key
		return path + "?" + query;
	}

	/**
	 * Remove API key parameter from the given query.
	 */
	private String removeApiParameter(final String query, final Pattern pattern) {
		final var apiMatcher = pattern.matcher(query);
		if (apiMatcher.find()) {
			// API Token is defined as a query parameter, we can remove it
			return ObjectUtils.getIfNull(apiMatcher.group(2), "")
					+ ObjectUtils.getIfNull(apiMatcher.group(4), "");
		}
		return query;
	}

	@Override
	protected HttpField filterServerResponseHeader(final HttpServletRequest clientRequest, final Response serverResponse,
			final HttpField field) {
		// Filter some headers
		final var lowerCase = field.getLowerCaseName();
		final var headerValue = field.getValue();
		return ArrayUtils.contains(IGNORE_RESPONSE_HEADERS, lowerCase) || IGNORE_RESPONSE_HEADER_VALUE.containsKey(lowerCase)
				&& headerValue.startsWith(IGNORE_RESPONSE_HEADER_VALUE.get(lowerCase)) ? null : field;
	}

	/**
	 * Indicates the request was in API or not.
	 *
	 * @param request The original request.
	 * @return <code>true</code> for API request.
	 */
	protected static boolean isApiRequest(final HttpServletRequest request) {
		return "XMLHttpRequest".equalsIgnoreCase(StringUtils.trimToEmpty(request.getHeader("X-Requested-With")))
				|| "application/json".equalsIgnoreCase(StringUtils.trimToEmpty(request.getHeader("Content-type")));
	}

	/**
	 * Is it a 404 like error?
	 *
	 * @param status the current status.
	 * @return the nearest managed status.
	 */
	protected int getManagedPlainPageError(final int status) {
		return ObjectUtils.getIfNull(MANAGED_PLAIN_ERROR.get(status), 0);
	}

	/**
	 * Is it a non AJAX 404 like error? .
	 *
	 * @param request the current request.
	 * @param status  the current status.
	 * @return 0 or the status to display.
	 */
	protected int needPlainPageErrorStatus(final HttpServletRequest request, final int status) {
		final var plainStatus = getManagedPlainPageError(status);
		return plainStatus == 0 || isApiRequest(request) ? 0 : plainStatus;
	}

	@Override
	protected void onServerResponseHeaders(final HttpServletRequest clientRequest, HttpServletResponse proxyResponse, Response serverResponse) {
		if (needPlainPageErrorStatus(clientRequest, serverResponse.getStatus()) == 0) {
			super.onServerResponseHeaders(clientRequest, proxyResponse, serverResponse);
		} else {
			// Standard 404 page
			proxyResponse.addHeader("Content-Type", "text/html");
		}
		proxyResponse.addHeader("Access-Control-Allow-Origin", corsOrigin);
		proxyResponse.addHeader("Vary", corsVary);
		final var runAs = RunAs.active(clientRequest);
		if (runAs != null) {
			proxyResponse.addHeader(RunAs.HEADER, String.valueOf(runAs.expires()));
		}
		if (clientRequest.getAttribute(BENCH_START) instanceof Long start) {
			// Bench only: time from the proxy receiving the request to receiving the API response headers
			proxyResponse.addHeader("Server-Timing",
					String.format(Locale.ROOT, "proxy;dur=%.3f", (System.nanoTime() - start) / 1_000_000d));
		}
	}

	/**
	 * Indicates the request targets the bench API, the only one receiving the proxy timing.
	 *
	 * @param request The original request.
	 * @return <code>true</code> for a bench request.
	 */
	static boolean isBenchRequest(final HttpServletRequest request) {
		return Strings.CS.removeStart(request.getRequestURI(), request.getContextPath()).startsWith(BENCH_PATH);
	}

	/**
	 * Return root request.
	 *
	 * @param request the current request.
	 * @return the root (container) {@link ServletRequest}.
	 */
	protected ServletRequest getRoot(final ServletRequest request) {
		return request instanceof HttpServletRequestWrapper hReq ? getRoot(hReq.getRequest()) : request;
	}

	@Override
	protected Set<String> findConnectionHeaders(final HttpServletRequest clientRequest) {
		final var ignoreRequestHeader = new HashSet<>(
				CollectionUtils.emptyIfNull(super.findConnectionHeaders(clientRequest)));

		// Drop cookie headers forward from FRONT to BACK by default, only filtered ones will be added
		ignoreRequestHeader.add(HEADER_COOKIE);

		// Jetty compares the lower-case client header names: a forged principal header would reach the API first
		Stream.of(HEADER_USER, apiKeyHeader, apiUserHeader).filter(Objects::nonNull).map(h -> h.toLowerCase(Locale.ROOT))
				.forEach(ignoreRequestHeader::add);

		// Only an API key request may send the run-as headers, the API checks the key against the administrator. The
		// UI adds them to a browser request, from the run-as granted in its session.
		if (!isApiKeyRequest(clientRequest)) {
			ignoreRequestHeader.add(RunAs.VIA_USER_HEADER);
			ignoreRequestHeader.add(LOCAL_ROLES_HEADER);
		}
		return ignoreRequestHeader;
	}
}

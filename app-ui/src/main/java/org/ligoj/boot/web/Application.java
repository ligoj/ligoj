/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.boot.web;

import org.eclipse.jetty.ee11.servlet.ErrorPageErrorHandler;
import org.eclipse.jetty.ee11.webapp.AbstractConfiguration;
import org.eclipse.jetty.ee11.webapp.WebAppContext;
import org.ligoj.app.http.proxy.BackendProxyServlet;
import org.ligoj.app.http.proxy.UiSecurityFacts;
import org.ligoj.app.http.proxy.HtmlProxyFilter;
import org.ligoj.app.http.security.CacheBustingFilter;
import org.ligoj.app.http.proxy.RunAsServlet;
import org.ligoj.app.http.security.CaptchaFilter;
import org.ligoj.app.http.security.CaptchaServlet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.error.ErrorPage;
import org.springframework.boot.web.error.ErrorPageRegistrar;
import org.springframework.boot.jetty.servlet.JettyServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.autoconfigure.servlet.ForwardedHeaderFilterCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ImportResource;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.context.AbstractSecurityWebApplicationInitializer;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.web.context.request.RequestContextListener;
import org.springframework.web.filter.CharacterEncodingFilter;
import org.springframework.web.filter.DelegatingFilterProxy;

import java.util.HashMap;
import java.util.Map;

/**
 * Application entry point.
 */
@SpringBootApplication
@ImportResource("classpath:/META-INF/spring/application.xml")
public class Application extends SpringBootServletInitializer {

	private static final String SERVICE_RECOVERY = "/rest/service/password/recovery/*";
	private static final String SERVICE_RESET = "/rest/service/password/reset/*";

	@Value("${ligoj.endpoint.manage.url:http://localhost:8081/ligoj-api/manage}")
	private String endpointManagement;

	@Value("${ligoj.endpoint.api.url:http://localhost:8081/ligoj-api/rest}")
	private String endpointApi;

	@Value("${ligoj.endpoint.plugins.url:http://localhost:8081/ligoj-api/webjars}")
	private String endpointPlugin;

	@Value("${app-env:auto}")
	protected String environmentCode;

	@Value("${ligoj.security.oauth2.username-attribute:email}")
	protected String usernameOAuth2Attribute;

	@Value("${ligoj.security.login.url:/login.html}")
	private String loginUrl;

	/**
	 * The UI settings read for the security facts sent to the API.
	 */
	@Autowired
	private Environment environment;

	/**
	 * {@code Access-Control-Allow-Origin} value echoed by the backend proxy responses. Defaults to {@code *} (open) —
	 * safe here because the proxy never emits {@code Access-Control-Allow-Credentials}, so browsers won't attach the
	 * session cookie to a cross-origin call. Set it to a specific origin (e.g. the Vite dev server
	 * {@code http://localhost:5173}) to accept credentialed/preflighted requests from that origin during debug.
	 */
	@Value("${ligoj.cors.origin:*}")
	private String corsOrigin;

	/**
	 * The last loaded context.
	 */
	protected static ConfigurableApplicationContext lastContext;

	@Override
	protected SpringApplicationBuilder configure(final SpringApplicationBuilder application) {
		return application.sources(Application.class);
	}

	/**
	 * Require main either invoked from IDE, either from the CLI
	 *
	 * @param args Application arguments.
	 */
	public static void main(final String[] args) {
		lastContext = SpringApplication.run(Application.class, args);
	}

	/**
	 * Configure management servlet.
	 *
	 * @return management servlet configuration.
	 */
	@Bean
	public ServletRegistrationBean<BackendProxyServlet> managementServlet() {
		// Due to the current limitation of BackendProxyServlet
		System.setProperty("ligoj.endpoint.manage.url", endpointManagement);
		return newBackend("managementProxy", "ligoj.endpoint.manage", "/manage", "/manage/*");
	}

	/**
	 * Configure API proxy servlet.
	 *
	 * @return API proxy servlet configuration.
	 */
	@Bean
	public ServletRegistrationBean<BackendProxyServlet> apiProxyServlet() {
		// Due to the current limitation of BackendProxyServlet
		System.setProperty("ligoj.endpoint.api.url", endpointApi);
		final var registration = newBackend("apiProxy", "ligoj.endpoint.api", "/rest", "/rest/*");
		registration.addInitParameter("uiFacts", new UiSecurityFacts(environment).staticPart());
		return registration;
	}

	/**
	 * Configure plugin proxy servlet.
	 *
	 * @return plugin servlet configuration.
	 */
	@Bean
	public ServletRegistrationBean<BackendProxyServlet> pluginProxyServlet() {
		// Due to the current limitation of BackendProxyServlet
		System.setProperty("ligoj.endpoint.plugins.url", endpointPlugin);
		return newBackend("pluginProxy", "ligoj.endpoint.plugins", "/main", "/main/*");
	}

	/**
	 * Create a new {@link BackendProxyServlet} servlet.
	 *
	 * @param name             The servlet name.
	 * @param configurationKey The end-point system property prefix.
	 * @param prefix           The servlet prefix.
	 * @param mapping          The servlet mapping URL.
	 * @return {@link ServletRegistrationBean} with a new registered {@link BackendProxyServlet}.
	 */
	private ServletRegistrationBean<BackendProxyServlet> newBackend(final String name, final String configurationKey, final String prefix,
			final String... mapping) {
		final var initParameters = new HashMap<String, String>();
		configureServletParameter(initParameters, configurationKey, "prefix", prefix);
		configureServletParameter(initParameters, configurationKey, "url", null);
		configureServletParameter(initParameters, configurationKey, "proxyTo", System.getProperty(configurationKey + ".url"));
		configureServletParameter(initParameters, configurationKey, "idleTimeout", "120000");
		configureServletParameter(initParameters, configurationKey, "maxThreads", "50");
		configureServletParameter(initParameters, configurationKey, "timeout", "0");
		configureServletParameter(initParameters, configurationKey, "apiKeyParameter", "api-key");
		configureServletParameter(initParameters, configurationKey, "apiKeyHeader", "x-api-key");
		configureServletParameter(initParameters, configurationKey, "apiUserParameter", "api-user");
		configureServletParameter(initParameters, configurationKey, "apiUserHeader", "x-api-user");
		configureServletParameter(initParameters, configurationKey, "responseBufferSize", String.valueOf(16 * 1024));
		configureServletParameter(initParameters, configurationKey, "requestBufferSize", String.valueOf(4 * 1024));
		configureServletParameter(initParameters, configurationKey, "maxConnections", "512");
		configureServletParameter(initParameters, configurationKey, "cors-origin", corsOrigin);
		configureServletParameter(initParameters, configurationKey, "cors-vary", "Origin");
		configureServletParameter(initParameters, configurationKey, "usernameOAuth2Attribute", usernameOAuth2Attribute);

		final var registrationBean = new ServletRegistrationBean<>(new BackendProxyServlet(), mapping);
		registrationBean.setInitParameters(initParameters);
		registrationBean.setName(name);
		return registrationBean;
	}

	private void configureServletParameter(final Map<String, String> config, final String configurationKey, final String name, final String defaultValue) {
		config.put(name, System.getProperty(configurationKey + "." + name, defaultValue));
	}

	/**
	 * Source-run (IDE / {@code spring-boot:run}) document root. Spring Boot 4 dropped the deprecated
	 * {@code src/main/webapp} fallback, and this application serves its static pages (login.html, index.html,
	 * assets) through the SERVLET CONTAINER only — there is no Spring MVC on the classpath — so without a
	 * document root every static resource is a 404 when running from sources, whatever the context path. WAR and
	 * exploded-WAR deployments resolve their own document root and the relative directory does not exist there:
	 * this customizer is then a no-op.
	 *
	 * @return The Jetty factory customizer setting the development document root when available.
	 */
	@Bean
	public WebServerFactoryCustomizer<JettyServletWebServerFactory> devDocumentRoot() {
		return factory -> java.util.stream.Stream.of("src/main/webapp", "app-ui/src/main/webapp")
				.map(java.io.File::new).filter(java.io.File::isDirectory).findFirst()
				.ifPresent(factory::setDocumentRoot);
	}

	/**
	 * Configure the page of the errors without their own one, see {@link #containerCustomizer()}. The default page of Jetty
	 * shows the Java classes, the servlet and the stack trace to anyone.
	 *
	 * @return The Jetty factory customizer setting an error page for each kind of error.
	 */
	@Bean
	public WebServerFactoryCustomizer<JettyServletWebServerFactory> defaultErrorPages() {
		// This configuration runs after the one of Spring Boot, which creates the error handler
		return factory -> factory.addConfigurations(new AbstractConfiguration(new AbstractConfiguration.Builder()) {
			@Override
			public void configure(final WebAppContext context) {
				final var handler = (ErrorPageErrorHandler) context.getErrorHandler();
				handler.addErrorPage(400, 499, "/400.html");
				handler.addErrorPage(500, 599, "/500.html");
			}
		});
	}

	/**
	 * Keep the redirects relative to the address known by the browser. The <code>X-Forwarded-Host</code> header is sent by
	 * the reverse proxy, but also by any client when this proxy does not replace it: it must not choose the target host.
	 *
	 * @return The customizer of the filter reading the headers of the reverse proxy.
	 */
	@Bean
	public ForwardedHeaderFilterCustomizer relativeRedirects() {
		return filter -> filter.setRelativeRedirects(true);
	}

	/**
	 * Configure the browser run-as servlet, holding in the HTTP session the run-as granted by the API.
	 *
	 * @return The run-as servlet registration.
	 */
	@Bean
	public ServletRegistrationBean<RunAsServlet> runAsServlet() {
		final var registration = new ServletRegistrationBean<>(new RunAsServlet(), "/rest/security/run-as");
		registration.addInitParameter("apiEndpoint", endpointApi);
		registration.addInitParameter("usernameOAuth2Attribute", usernameOAuth2Attribute);
		registration.setName("runAs");
		return registration;
	}

	/**
	 * Configure captcha servlet.
	 *
	 * @return captcha configuration.
	 */
	@Bean
	public ServletRegistrationBean<CaptchaServlet> captchaServlet() {
		return new ServletRegistrationBean<>(new CaptchaServlet(), "/captcha.png");
	}

	/**
	 * Configure security filter.
	 *
	 * @return security filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<DelegatingFilterProxy> securityFilterChainRegistration() {
		final var filter = new DelegatingFilterProxy();
		filter.setTargetBeanName(AbstractSecurityWebApplicationInitializer.DEFAULT_FILTER_NAME);
		final var registrationBean = new FilterRegistrationBean<>(filter);
		registrationBean.setName(AbstractSecurityWebApplicationInitializer.DEFAULT_FILTER_NAME);
		registrationBean.addUrlPatterns("/*");
		registrationBean.setOrder(1);
		return registrationBean;
	}

	/**
	 * Configure charset filter.
	 *
	 * @return charset filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<CharacterEncodingFilter> characterEncodingFilter() {
		final var registrationBean = new FilterRegistrationBean<>(new CharacterEncodingFilter());
		registrationBean.addUrlPatterns("*.html", "*.js", "/");
		final var initParameters = new HashMap<String, String>();
		initParameters.put("encoding", "UTF-8");
		registrationBean.setInitParameters(initParameters);
		registrationBean.setOrder(5);
		return registrationBean;
	}

	/**
	 * Configure Html proxy filter.
	 *
	 * @return Html proxy filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<HtmlProxyFilter> htmlProxyFilter() {
		final var proxyFilter = new HtmlProxyFilter();
		proxyFilter.setSuffix(getEnvironment());
		final var registrationBean = new FilterRegistrationBean<>(proxyFilter);
		registrationBean.addUrlPatterns(SecurityConfiguration.INDEX_HTML, "/", loginUrl);
		registrationBean.setOrder(10);
		return registrationBean;
	}

	/**
	 * Configure cache filter.
	 *
	 * @return cache filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<CacheBustingFilter> cacheFilter() {
		final var registrationBean = new FilterRegistrationBean<>(new CacheBustingFilter(31556926));
		registrationBean.addUrlPatterns("/dist/*", "/img/*", "/themes/*", "/favicon.ico");
		registrationBean.setOrder(15);
		return registrationBean;
	}

	/**
	 * Configure the cache filter of the runtime plugin assets. Unlike the static assets above, plugin bundles
	 * (<code>/main/&lt;plugin&gt;/vue/index.js</code>, nls, CSS) live at STABLE URLs whose content changes on every
	 * plugin upgrade. The host requests them with a <code>?v=&lt;digest&gt;</code> token (the
	 * <code>PluginsClassLoader</code> plugin digest exposed in the session as
	 * <code>applicationSettings.digestVersion</code>, rotated on any plugin change) — such versioned requests are
	 * cached for a year as immutable, while unversioned requests are revalidated on each load.
	 *
	 * @return plugin cache filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<CacheBustingFilter> pluginCacheFilter() {
		final var registrationBean = new FilterRegistrationBean<>(new CacheBustingFilter(31556926, true));
		registrationBean.addUrlPatterns("/main/*");
		registrationBean.setOrder(16);
		return registrationBean;
	}

	/**
	 * Configure CAPTCHA filter.
	 *
	 * @return CAPTCHA filter configuration.
	 */
	@Bean
	public FilterRegistrationBean<CaptchaFilter> captchaFilter() {
		final var registrationBean = new FilterRegistrationBean<>(new CaptchaFilter());
		registrationBean.addUrlPatterns(SERVICE_RESET, SERVICE_RECOVERY);
		registrationBean.setOrder(100);
		return registrationBean;
	}

	/**
	 * Fix the system environment from "auto" to the guess value.
	 *
	 * @return The computed web environment.
	 */
	protected String getEnvironment() {
		// Auto detect environment variable
		if ("auto".equals(environmentCode)) {
			if (System.getProperty("java.class.path", "").contains(".war")) {
				return "-prod";
			}
			return "";
		}
		// Export to same property
		return environmentCode;
	}

	/**
	 * Configure request context listener.
	 *
	 * @return request context listener configuration.
	 */
	@Bean
	public RequestContextListener requestContextListener() {
		return new RequestContextListener();
	}

	/**
	 * Configure session manager.
	 *
	 * @return session manager configuration.
	 */
	@Bean
	public HttpSessionEventPublisher httpSessionEventPublisher() {
		return new HttpSessionEventPublisher();
	}

	/**
	 * Configure error mapper.
	 *
	 * @return error mapper configuration.
	 */
	@Bean
	public ErrorPageRegistrar containerCustomizer() {
		return registry -> registry.addErrorPages(new ErrorPage(HttpStatus.INTERNAL_SERVER_ERROR, "/500.html"),
				new ErrorPage(HttpStatus.UNAUTHORIZED, "/403.html"), new ErrorPage(HttpStatus.FORBIDDEN, "/403.html"),
				new ErrorPage(HttpStatus.NOT_FOUND, "/404.html"), new ErrorPage(HttpStatus.METHOD_NOT_ALLOWED, "/404.html"),
				new ErrorPage(HttpStatus.SERVICE_UNAVAILABLE, "/503.html"));
	}
}

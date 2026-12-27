/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Supplier;

import org.apache.commons.lang3.ObjectUtils;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

import com.hazelcast.config.Config;
import com.hazelcast.core.Hazelcast;
import com.hazelcast.core.HazelcastInstance;

/**
 * The Hazelcast cache listens on the loopback interface only: its port has no authentication, and the caches hold
 * decrypted configuration values and the authorities of the users. Bound to all the interfaces fails, to a chosen
 * non-loopback interface, as a cluster needs, is partial.
 */
@Component
public class CacheNetworkCheck extends AbstractSecurityCheck {

	/**
	 * The running Hazelcast instances.
	 */
	Supplier<Collection<HazelcastInstance>> instances = Hazelcast::getAllHazelcastInstances;

	/**
	 * Build the check.
	 */
	public CacheNetworkCheck() {
		super("cache-network", CheckCategory.PLATFORM, 3, null);
	}

	private static String property(final Config config, final String name) {
		return ObjectUtils.firstNonNull(config.getProperty(name), System.getProperty(name));
	}

	private static boolean isLoopback(final String address) {
		return address.startsWith("127.") || "::1".equals(address);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var all = instances.get();
		if (all.isEmpty()) {
			return CheckResult.na(this);
		}
		final var exposed = new ArrayList<String>();
		final var chosen = new ArrayList<String>();
		for (final var instance : all) {
			final var config = instance.getConfig();
			final var network = config.getNetworkConfig();
			final var label = instance.getName() + ":" + network.getPort();
			final var bindAny = ObjectUtils.firstNonNull(property(config, "hazelcast.socket.server.bind.any"),
					property(config, "hazelcast.socket.bind.any"), "true");
			if (Boolean.parseBoolean(bindAny)) {
				exposed.add(label);
			} else if (!network.getInterfaces().isEnabled()
					|| !network.getInterfaces().getInterfaces().stream().allMatch(CacheNetworkCheck::isLoopback)) {
				chosen.add(label);
			}
		}
		if (!exposed.isEmpty()) {
			exposed.addAll(chosen);
			return CheckResult.fail(this).withItems(exposed);
		}
		return chosen.isEmpty() ? CheckResult.pass(this) : CheckResult.partial(this, 0.5).withItems(chosen);
	}
}

/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.model.ParameterType;

/**
 * A parameter value with its parameter definition and owner.
 *
 * @param parameter    The parameter identifier.
 * @param secured      The parameter is declared secured: its values must be encrypted.
 * @param type         The parameter type.
 * @param data         The stored value, encrypted or not.
 * @param external     The external source, <code>null</code> when {@link #data} is the value.
 * @param node         The owning node identifier, <code>null</code> for a subscription value.
 * @param subscription The owning subscription identifier, <code>null</code> for a node value.
 * @param project      The project identifier of the owning subscription, <code>null</code> for a node value.
 */
public record ParameterRow(String parameter, boolean secured, ParameterType type, String data, String external,
		String node, Integer subscription, Integer project) {

	/**
	 * Return the owner, as shown in the check items.
	 *
	 * @return The node identifier, or <code>project/&lt;id&gt;/subscription/&lt;id&gt;</code>.
	 */
	public String owner() {
		return node == null ? "project/" + project + "/subscription/" + subscription : node;
	}

	/**
	 * Return the item naming this value: its owner and its parameter.
	 *
	 * @return The item.
	 */
	public String item() {
		return owner() + " " + parameter;
	}
}

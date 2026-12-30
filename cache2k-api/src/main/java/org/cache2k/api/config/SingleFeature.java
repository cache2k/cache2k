// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * Feature that distinct type is only present once.
 *
 * <p>Rationale: We could use toggle feature instead, however, maybe
 * we want to add features that do not need to be toggled.
 *
 * @author Jens Wilke
 */
public interface SingleFeature extends Feature { }

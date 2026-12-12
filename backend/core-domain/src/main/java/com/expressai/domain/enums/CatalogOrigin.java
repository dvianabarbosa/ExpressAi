package com.expressai.domain.enums;

/** How a bot's CATALOG asset came to exist: created by us under the owner's Meta business, or an
 *  existing Commerce Manager catalog the owner attached by id. Detach never deletes in Meta either
 *  way; the origin is informational. */
public enum CatalogOrigin { CREATED, ATTACHED }

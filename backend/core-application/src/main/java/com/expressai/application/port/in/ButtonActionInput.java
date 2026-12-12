package com.expressai.application.port.in;

import com.expressai.domain.enums.ButtonActionType;

/** One template button's action as submitted from the editor, index-aligned with the button labels.
 *  {@code param} is the fixed pledge quantity for {@link ButtonActionType#PLEDGE}, null otherwise.
 *  {@link ButtonActionType#AI} entries are the default and are not persisted as bindings. */
public record ButtonActionInput(ButtonActionType type, Integer param) {}

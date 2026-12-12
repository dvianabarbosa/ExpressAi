package com.expressai.domain.enums;

/** How a Lab post's images come to exist: TEMPLATE renders hand-designed artboards through
 *  Chromium; AI hands the whole card to the image model. Chosen at generate, never changed by
 *  an edit. */
public enum DesignMode { TEMPLATE, AI }

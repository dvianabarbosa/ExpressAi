package com.expressai.application.product;

/** Which product a deployment serves — see {@link ProductFlavorPolicy}. */
public enum ProductFlavor {
  /** The standard multi-vertical product (app.expressai.bot). Owners author their bot's
   *  personality and pick a category. Default when {@code PRODUCT_FLAVOR} is unset. */
  EXPRESSAI,

  /** The HRExpress deployment (hrapp.expressai.bot, own database). Every bot is an HR
   *  assistant: the system prompt is platform-fixed and personality/category are locked. */
  HR
}

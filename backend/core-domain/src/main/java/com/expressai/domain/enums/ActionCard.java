package com.expressai.domain.enums;

/** A card an assistant message in the owner thread can carry. A card only hands the owner a job
 *  that nobody else can do (Meta's popup or Google's consent screen need their own login); it
 *  keeps no state, because the dashboard reads the live connection state to show "Connect" or
 *  "Done". */
public enum ActionCard {
  CONNECT_WHATSAPP,
  CONNECT_INSTAGRAM,
  CONNECT_GOOGLE
}

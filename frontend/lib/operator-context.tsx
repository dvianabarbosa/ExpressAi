"use client";

import { createContext, useContext } from "react";

// Whether the signed-in account is an operator. Decided on the server (lib/admin.ts) from
// OPERATOR_EMAILS; the browser only ever receives this boolean, never the list.
const OperatorContext = createContext(false);

export function OperatorProvider({
  isOperator,
  children,
}: {
  isOperator: boolean;
  children: React.ReactNode;
}) {
  return <OperatorContext.Provider value={isOperator}>{children}</OperatorContext.Provider>;
}

export function useIsOperator(): boolean {
  return useContext(OperatorContext);
}

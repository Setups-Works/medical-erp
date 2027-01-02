"use client";

import { createContext } from "react";

/**
 * False for a screen that is kept but not shown (a work tab behind another). Dialogs and drawers are drawn outside their
 * screen, so hiding it would leave them over the next one: they close meanwhile and open again with their screen.
 */
export const OverlayScope = createContext(true);

package com.setupsworks.marunthagam.modules.auth.domain;

/** How a session keeps its refresh token. A token is accepted only through the channel it was given out on. */
public enum SessionChannel {
    /** The HttpOnly cookie of a browser or the desktop app. */
    WEB,
    /** The secure store of the phone app, sent and received in the body. */
    APP
}

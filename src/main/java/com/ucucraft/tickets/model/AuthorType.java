package com.ucucraft.tickets.model;

public enum AuthorType {
    /** An owner of the ticket, in game or from their Telegram. */
    PLAYER,
    /** Staff in game or on the console. */
    ADMIN,
    /** Staff from a Telegram staff chat. */
    TELEGRAM,
    /** Something that happened, such as a battle starting. */
    SYSTEM
}

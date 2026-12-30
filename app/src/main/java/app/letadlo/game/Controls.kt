package app.letadlo.game

/** Zdroj ovládání: do ±1 drží úhel, za touto mezí je rezerva a akrobacie do ±MAX_INPUT. */
interface Controls {
    /** Kladné = zatáčka doprava. */
    val roll: Float

    /** Kladné = nos nahoru. */
    val pitch: Float

    /** Probíhá kalibrace neutrální polohy telefonu. */
    val calibrating: Boolean
}

package com.unciv.ui.popups.options

internal class GameplayTab(
    optionsPopup: OptionsPopup
) : OptionsPopupTab(optionsPopup) {
    override fun lateInitialize() {
        addCheckbox("Check for idle units", settings::checkForDueUnits, updateWorld = true)
        addCheckbox("Move units with a single tap", settings::singleTapMove)
        addCheckbox("Order trade offers by amount", settings::orderTradeOffersByAmount)
        addCheckbox("Ask for confirmation when pressing next turn", settings::confirmNextTurn)

        super.lateInitialize()
    }
}

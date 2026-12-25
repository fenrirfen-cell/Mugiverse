package com.mugiverse.community.party

/** Your picture in a friend's Watch Party when theirs has another quality (owner-approved, Dec 25: nobody gets a lower quality because of a friend). */
enum class PictureChoice(val title: String, val text: String) {
    Ask("Ask me", "Only when my friend has another quality"),
    Mine("Always my best", "Never lower because of a friend"),
    Same("Same as my friend", "When I have the same copy"),
}

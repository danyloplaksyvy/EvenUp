package com.dps.setry.core.designsystem.api

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Assets exported from the Figma design system (`docs/design/figma/exports/`).
 * Feature modules reference assets through these types, never through raw resource names.
 */

/** The 42 icons from the Figma `Icons` frame, 24 dp stroke icons tinted at use. */
enum class SetryIcon(@DrawableRes val res: Int) {
    Alert(R.drawable.setry_ic_alert),
    ArrowIn(R.drawable.setry_ic_arrow_in),
    ArrowLeft(R.drawable.setry_ic_arrow_left),
    ArrowOut(R.drawable.setry_ic_arrow_out),
    Backspace(R.drawable.setry_ic_backspace),
    Bank(R.drawable.setry_ic_bank),
    Bell(R.drawable.setry_ic_bell),
    Cake(R.drawable.setry_ic_cake),
    Calendar(R.drawable.setry_ic_calendar),
    Car(R.drawable.setry_ic_car),
    Cart(R.drawable.setry_ic_cart),
    Cash(R.drawable.setry_ic_cash),
    Check(R.drawable.setry_ic_check),
    ChevronDown(R.drawable.setry_ic_chevron_down),
    ChevronRight(R.drawable.setry_ic_chevron_right),
    Clock(R.drawable.setry_ic_clock),
    Gift(R.drawable.setry_ic_gift),
    Home(R.drawable.setry_ic_home),
    Link(R.drawable.setry_ic_link),
    LogOut(R.drawable.setry_ic_log_out),
    Mail(R.drawable.setry_ic_mail),
    Moon(R.drawable.setry_ic_moon),
    More(R.drawable.setry_ic_more),
    Pencil(R.drawable.setry_ic_pencil),
    Percent(R.drawable.setry_ic_percent),
    Plane(R.drawable.setry_ic_plane),
    Plus(R.drawable.setry_ic_plus),
    Receipt(R.drawable.setry_ic_receipt),
    Scan(R.drawable.setry_ic_scan),
    Search(R.drawable.setry_ic_search),
    Shield(R.drawable.setry_ic_shield),
    Sliders(R.drawable.setry_ic_sliders),
    Smile(R.drawable.setry_ic_smile),
    Star(R.drawable.setry_ic_star),
    Swap(R.drawable.setry_ic_swap),
    Ticket(R.drawable.setry_ic_ticket),
    Trash(R.drawable.setry_ic_trash),
    UserPlus(R.drawable.setry_ic_user_plus),
    Users(R.drawable.setry_ic_users),
    Utensils(R.drawable.setry_ic_utensils),
    X(R.drawable.setry_ic_x),
    Zap(R.drawable.setry_ic_zap),
}

/** Icon sizes from Figma: [S] in chips, [M] in rows and fields. */
object SetryIconSize {
    val S: Dp = 20.dp
    val M: Dp = 24.dp
}

/** Draws a [SetryIcon]. Pass `null` [contentDescription] only for decorative icons. */
@Composable
fun SetryIconImage(
    icon: SetryIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = SetryTheme.colors.textPrimary,
) {
    Icon(
        painter = painterResource(icon.res),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}

/** Character pose from the Figma `Cast and illustrations` frame. */
enum class SetryPose { Wave, Cheer }

/** The eight mascot characters. Each has two full-body poses and a circular avatar. */
enum class SetryCharacter(
    @DrawableRes private val wave: Int,
    @DrawableRes private val cheer: Int,
    @DrawableRes val avatar: Int,
) {
    Boo(R.drawable.setry_character_boo_wave, R.drawable.setry_character_boo_cheer, R.drawable.setry_avatar_boo),
    Puff(R.drawable.setry_character_puff_wave, R.drawable.setry_character_puff_cheer, R.drawable.setry_avatar_puff),
    Rosie(R.drawable.setry_character_rosie_wave, R.drawable.setry_character_rosie_cheer, R.drawable.setry_avatar_rosie),
    Nova(R.drawable.setry_character_nova_wave, R.drawable.setry_character_nova_cheer, R.drawable.setry_avatar_nova),
    Tri(R.drawable.setry_character_tri_wave, R.drawable.setry_character_tri_cheer, R.drawable.setry_avatar_tri),
    Lovey(R.drawable.setry_character_lovey_wave, R.drawable.setry_character_lovey_cheer, R.drawable.setry_avatar_lovey),
    Clover(R.drawable.setry_character_clover_wave, R.drawable.setry_character_clover_cheer, R.drawable.setry_avatar_clover),
    Gum(R.drawable.setry_character_gum_wave, R.drawable.setry_character_gum_cheer, R.drawable.setry_avatar_gum),
    ;

    @DrawableRes
    fun pose(pose: SetryPose): Int = when (pose) {
        SetryPose.Wave -> wave
        SetryPose.Cheer -> cheer
    }

    companion object {
        /** Deterministic character for a stable key, for people who have not picked one. */
        fun forKey(key: String): SetryCharacter = entries[key.hashCode().mod(entries.size)]

        /** The character a person picked ([pickedKey], a name such as "CLOVER"), else one from [userId]. */
        fun forPerson(pickedKey: String?, userId: String): SetryCharacter =
            pickedKey?.let { key -> entries.firstOrNull { it.name.equals(key, ignoreCase = true) } } ?: forKey(userId)
    }
}

/** Full-body character art. Decorative unless a [contentDescription] is given. */
@Composable
fun SetryCharacterArt(
    character: SetryCharacter,
    pose: SetryPose,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Image(
        painter = painterResource(character.pose(pose)),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

/** Logo variants from the Figma `Logo` component. */
enum class SetryLogo(@DrawableRes val res: Int) {
    StackedWhite(R.drawable.setry_logo_stacked_white),
    StackedInk(R.drawable.setry_logo_stacked_ink),
    StackedGreen(R.drawable.setry_logo_stacked_green),
    InlineWhite(R.drawable.setry_logo_inline_white),
    InlineInk(R.drawable.setry_logo_inline_ink),
    InlineGreen(R.drawable.setry_logo_inline_green),
}

@Composable
fun SetryLogoImage(
    logo: SetryLogo,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(logo.res),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

/**
 * Scene illustrations. The artwork has a transparent background; screens paint the stage color
 * behind it (for example `stagePink` behind [DebtFree]).
 */
enum class SetryScene(@DrawableRes val res: Int) {
    Splash(R.drawable.setry_scene_splash),
    SplitTheBill(R.drawable.setry_scene_split_the_bill),
    GroupHug(R.drawable.setry_scene_group_hug),
    DebtFree(R.drawable.setry_scene_debt_free),
    SignIn(R.drawable.setry_scene_sign_in),
    SignInFingers(R.drawable.setry_scene_sign_in_fingers),
    SettledUp(R.drawable.setry_scene_settled_up),
    FirstGroup(R.drawable.setry_scene_first_group),
    InviteFriends(R.drawable.setry_scene_invite_friends),
    Pro(R.drawable.setry_scene_pro),
}

@Composable
fun SetrySceneImage(
    scene: SetryScene,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
) {
    Image(
        painter = painterResource(scene.res),
        contentDescription = contentDescription,
        modifier = modifier,
        alignment = alignment,
        contentScale = contentScale,
    )
}

/** Picked characters by user id ("CLOVER"…), provided by the app for every screen. */
val LocalPickedCharacters = androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }

/** A person's picked character, else the one derived from their user id. */
@Composable
fun SetryCharacter.Companion.forUser(userId: String): SetryCharacter =
    forPerson(LocalPickedCharacters.current[userId], userId)

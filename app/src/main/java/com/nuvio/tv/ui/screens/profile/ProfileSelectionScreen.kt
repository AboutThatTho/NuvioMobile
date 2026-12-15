package com.nuvio.tv.ui.screens.profile

import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioMotion

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.brandWordmarkResource

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.sync.SetProfilePinResult
import com.nuvio.tv.data.remote.supabase.ProfileBackgroundCatalogItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.membership.Membership
import com.nuvio.tv.domain.model.ProfileBackgroundSelection
import com.nuvio.tv.domain.model.resolveProfileBackgroundSelection
import kotlinx.coroutines.delay

internal object ProfileSelectionSpacing {
    val ScreenPaddingHorizontal = NuvioTheme.spacing.huge
    val ScreenPaddingVertical = NuvioTheme.spacing.xxxl
    val LogoHeight = 44.dp
    val LogoToHeading = 28.dp
    val HeadingToSubheading = NuvioTheme.spacing.md
    val GridItemGap = 28.dp
    val CompactGridItemGap = NuvioTheme.spacing.md
    val CardWidth = 152.dp
    val CompactCardWidth = 128.dp
    val CardPaddingHorizontal = 10.dp
    val CardPaddingVertical = NuvioTheme.spacing.sm
    val AvatarContainer = 126.dp
    val CompactAvatarContainer = 104.dp
    val CompactAvatarSize = 82.dp
    val CompactFocusedAvatarSize = 88.dp
    val CompactOuterAvatarSize = 98.dp
    val CompactFocusedOuterAvatarSize = 104.dp
    val AvatarToName = NuvioTheme.spacing.md
    val CompactAvatarToName = 10.dp
    val NameToMeta = NuvioTheme.spacing.sm
    val MetaSlotHeight = NuvioTheme.spacing.lg
    val EditorPanelMaxWidth = 980.dp
    val EditorPanelGap = 28.dp
    val EditorPreviewWidth = 280.dp
    val EditorPreviewAvatarSize = 112.dp
    val EditorFieldRadius = 14.dp
    val EditorPreviewTopOffset = 28.dp
    val EditorDividerHeight = 320.dp
    val EditorDividerSpacing = 18.dp
    val PinKickerToHeading = 14.dp
    val PinHeadingToBoxes = 42.dp
    val PinBoxesToSupport = 26.dp
    val PinBoxSize = 118.dp
    val PinBoxGap = 14.dp
    val PinSupportMaxWidth = 720.dp
}

internal sealed interface ProfileBackgroundArtwork {
    data class Catalog(val background: ProfileBackgroundCatalogItem) : ProfileBackgroundArtwork
    data class Custom(val url: String) : ProfileBackgroundArtwork
}

internal val ProfileCardFocusEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
internal const val ProfilePinLength = 4

enum class ProfileSelectionMode {
    Selection,
    Management
}

internal sealed interface ProfilePinOverlayState {
    val profile: UserProfile

    data class Unlock(override val profile: UserProfile) : ProfilePinOverlayState
    data class Set(override val profile: UserProfile, val currentPin: String? = null) : ProfilePinOverlayState
    data class VerifyCurrentForChange(override val profile: UserProfile) : ProfilePinOverlayState
    data class VerifyCurrentForRemove(override val profile: UserProfile) : ProfilePinOverlayState
    data class VerifyCurrentForDelete(override val profile: UserProfile) : ProfilePinOverlayState
}

internal enum class ProfilePinEntryStage {
    Create,
    Confirm
}

@Composable
fun ProfileSelectionScreen(
    onProfileSelected: () -> Unit,
    onProfileClicked: () -> Unit = {},
    onProfileSelectionFailed: () -> Unit = {},
    onProfileFocusChanged: ((colorHex: String?, backgroundUrl: String?, memoryCacheKey: String?) -> Unit)? = null,
    onProfileThemeFocused: ((com.nuvio.tv.domain.model.AppTheme?) -> Unit)? = null,
    screenMode: ProfileSelectionMode = ProfileSelectionMode.Selection,
    onBackPress: (() -> Unit)? = null,
    viewModel: ProfileSelectionViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val profiles by viewModel.profiles.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val avatarCatalog by viewModel.avatarCatalog.collectAsState()
    val profileBackgroundCatalog by viewModel.profileBackgroundCatalog.collectAsState()
    val hasProfileBackgroundAccess by viewModel.hasProfileBackgroundAccess.collectAsState()
    val isCreating by viewModel.isCreating.collectAsState()
    val isSaving by viewModel.isSaving.collectAsState()
    val isCopyingSettings by viewModel.isCopyingSettings.collectAsState()
    val profileMatchGroups by viewModel.profileMatchGroups.collectAsState()
    val profilePinEnabled by viewModel.profilePinEnabled.collectAsState()
    val isPinOperationInProgress by viewModel.isPinOperationInProgress.collectAsState()
    val avatarImageUrlsById = remember(avatarCatalog, profiles) {
        buildMap {
            avatarCatalog.forEach { avatar -> put(avatar.id, avatar.imageUrl) }
            profiles.mapNotNull(UserProfile::avatarId).forEach { avatarId ->
                viewModel.getAvatarImageUrl(avatarId)?.let { imageUrl -> putIfAbsent(avatarId, imageUrl) }
            }
        }
    }
    val profileBackgroundsById = remember(profileBackgroundCatalog) {
        profileBackgroundCatalog.associateBy { it.id }
    }
    val memberAccess = Membership.access
    var focusedAvatarColor by remember { mutableStateOf(NuvioPrimitives.blue500) }
    var focusedProfileId by remember { mutableStateOf<Int?>(null) }
    var showCreateProfile by remember { mutableStateOf(false) }
    val createOverlayVisibility = remember { MutableTransitionState(false) }
    createOverlayVisibility.targetState = showCreateProfile
    var longPressedProfile by remember { mutableStateOf<UserProfile?>(null) }
    var suppressOptionsDialogFirstKeyUp by remember { mutableStateOf(true) }
    var profileToDelete by remember { mutableStateOf<UserProfile?>(null) }
    var profileToEdit by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyTarget by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyError by remember { mutableStateOf<String?>(null) }
    var pinOverlayState by remember { mutableStateOf<ProfilePinOverlayState?>(null) }
    var pinOverlayError by remember { mutableStateOf<String?>(null) }
    var profileActionMessage by remember { mutableStateOf<String?>(null) }
    val onProfileFocusedChange = remember(onProfileFocusChanged, onProfileThemeFocused) {
        { profile: UserProfile? ->
            focusedProfileId = profile?.id
            focusedAvatarColor = profile?.avatarColorHex?.let(::parseProfileColor) ?: Color(0xFF555555)
            Unit
        }
    }
    val focusedProfile = profiles.firstOrNull { it.id == focusedProfileId }
    val profileThemes by viewModel.profileThemes.collectAsState()
    val focusedBrandWordmarkRes = remember(focusedProfileId, profileThemes) {
        val pid = focusedProfileId ?: return@remember null
        val theme = profileThemes[pid]
        theme?.brandWordmarkResource
    }
    val selectProfile: (Int) -> Unit = { profileId ->
        if (!viewModel.isSelectingProfile) {
            onProfileClicked()
            viewModel.selectProfile(
                id = profileId,
                onComplete = onProfileSelected,
                onFailure = {
                    onProfileSelectionFailed()
                    profileActionMessage = context.getString(R.string.account_error_generic_retry)
                }
            )
        }
    }
    val isManagementMode = screenMode == ProfileSelectionMode.Management
    val screenTitle = if (isManagementMode) {
        stringResource(R.string.profile_manage_title)
    } else {
        stringResource(R.string.profile_selection_title)
    }
    val screenSubtitle = if (isManagementMode) {
        stringResource(R.string.profile_manage_subtitle)
    } else {
        stringResource(R.string.profile_selection_subtitle)
    }
    val screenHint = if (isManagementMode) {
        stringResource(R.string.profile_manage_hint)
    } else {
        stringResource(R.string.profile_selection_hint)
    }

    // Nothing is behind the start-up picker (Nuvio is Home): Back there left for the TV's own launcher for a moment.
    BackHandler { onBackPress?.invoke() }

    LaunchedEffect(profiles, activeProfileId) {
        val targetProfile = profiles.firstOrNull { it.id == focusedProfileId }
            ?: profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
        targetProfile?.let { profile ->
            focusedProfileId = profile.id
            focusedAvatarColor = parseProfileColor(profile.avatarColorHex)
        }
    }

    LaunchedEffect(profileToEdit, hasProfileBackgroundAccess) {
        if (profileToEdit != null && hasProfileBackgroundAccess) {
            viewModel.preloadProfileBackgrounds()
        }
    }

    // Close overlay when profile creation succeeds
    LaunchedEffect(isCreating) {
        if (!isCreating && showCreateProfile) {
            // Check if a new profile was just added
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val overlayProfileColor = pinOverlayState?.profile?.avatarColorHex?.let(::parseProfileColor)
        val backgroundProfile = pinOverlayState?.profile ?: focusedProfile
        val backgroundSelection = resolveProfileBackgroundSelection(
            profile = backgroundProfile,
            entitlements = memberAccess.entitlements
        )
        LaunchedEffect(backgroundSelection) {
            val selectedId = (backgroundSelection as? ProfileBackgroundSelection.Catalog)?.id
            if (selectedId != null) viewModel.loadProfileBackground(selectedId)
        }
        val profileBackground = when (backgroundSelection) {
            is ProfileBackgroundSelection.Catalog -> profileBackgroundsById[backgroundSelection.id]
                ?.takeIf { it.imageFile != null }
                ?.let {
                ProfileBackgroundArtwork.Catalog(it)
            }
            is ProfileBackgroundSelection.Custom -> ProfileBackgroundArtwork.Custom(backgroundSelection.url)
            null -> null
        }

        // Keep splash background in sync with whichever profile is focused
        // so the splash matches after the user clicks.
        LaunchedEffect(profileBackground, backgroundProfile) {
            val bgUrl = when (profileBackground) {
                is ProfileBackgroundArtwork.Custom -> profileBackground.url
                is ProfileBackgroundArtwork.Catalog -> profileBackground.background.imageFile?.toURI()?.toString()
                null -> null
            }
            val cacheKey = when (profileBackground) {
                is ProfileBackgroundArtwork.Catalog -> "profile-background-${profileBackground.background.id}-v${profileBackground.background.assetVersion}"
                is ProfileBackgroundArtwork.Custom -> "custom-profile-background-${profileBackground.url}"
                null -> null
            }
            onProfileFocusChanged?.invoke(
                backgroundProfile?.avatarColorHex,
                bgUrl,
                cacheKey
            )
        }

        LaunchedEffect(focusedProfileId, profileThemes) {
            val theme = focusedProfileId?.let { profileThemes[it] }
            onProfileThemeFocused?.invoke(theme)
        }

        ProfileSelectionBackground(
            focusedAvatarColor = overlayProfileColor ?: focusedAvatarColor,
            profileBackground = profileBackground
        )

        val slideRtl = isRtlLayout()
        AnimatedContent(
            targetState = pinOverlayState,
            transitionSpec = {
                val entering = fadeIn(tween(240)) + slideInHorizontally(
                    animationSpec = tween(320, easing = ProfileCardFocusEasing),
                    initialOffsetX = { fullWidth ->
                        (if (targetState == null) -fullWidth / 10 else fullWidth / 12).towardEnd(slideRtl)
                    }
                )
                val exiting = fadeOut(tween(NuvioMotion.tokens.durations.fast)) + slideOutHorizontally(
                    animationSpec = tween(240),
                    targetOffsetX = { fullWidth ->
                        (if (targetState == null) fullWidth / 12 else -fullWidth / 12).towardEnd(slideRtl)
                    }
                )
                entering togetherWith exiting
            },
            modifier = Modifier.fillMaxSize(),
            label = "profilePinTransition"
        ) { activePinOverlay ->
            if (activePinOverlay == null) {
                ProfileSelectionMainContent(
                    screenTitle = screenTitle,
                    screenSubtitle = screenSubtitle,
                    screenHint = screenHint,
                    isManagementMode = isManagementMode,
                    enabled = !createOverlayVisibility.currentState &&
                        !createOverlayVisibility.targetState && profileToEdit == null,
                    profiles = profiles,
                    activeProfileId = activeProfileId,
                    canAddProfile = viewModel.canAddProfile,
                    profilePinEnabled = profilePinEnabled,
                    avatarImageUrlsById = avatarImageUrlsById,
                    brandWordmarkRes = focusedBrandWordmarkRes,
                    profileThemes = profileThemes,
                    onProfileFocused = onProfileFocusedChange,
                    onProfileSelected = { profile ->
                        if (isManagementMode) {
                            suppressOptionsDialogFirstKeyUp = false
                            longPressedProfile = profile
                        } else {
                            if (profilePinEnabled[profile.id] == true) {
                                pinOverlayError = null
                                pinOverlayState = ProfilePinOverlayState.Unlock(profile)
                            } else {
                                selectProfile(profile.id)
                            }
                        }
                    },
                    onProfileLongPress = { profile ->
                        suppressOptionsDialogFirstKeyUp = true
                        longPressedProfile = profile
                    },
                    onAddProfileClick = { showCreateProfile = true }
                )
            } else {
                ProfilePinOverlay(
                    state = activePinOverlay,
                    isWorking = isPinOperationInProgress,
                    errorMessage = pinOverlayError,
                    onClearError = { pinOverlayError = null },
                    onDismiss = {
                        pinOverlayState = null
                        pinOverlayError = null
                    },
                    onSubmit = { pin ->
                        when (activePinOverlay) {
                            is ProfilePinOverlayState.Set -> {
                                viewModel.setProfilePin(
                                    activePinOverlay.profile.id,
                                    pin,
                                    activePinOverlay.currentPin
                                ) { result ->
                                    when (result) {
                                        is SetProfilePinResult.Success -> {
                                            pinOverlayState = null
                                            pinOverlayError = null
                                            profileActionMessage = context.getString(R.string.profile_pin_saved_for_profile, activePinOverlay.profile.name)
                                        }
                                        is SetProfilePinResult.CurrentPinRequired -> {
                                            pinOverlayState = ProfilePinOverlayState.VerifyCurrentForChange(
                                                activePinOverlay.profile
                                            )
                                            pinOverlayError = context.getString(R.string.profile_pin_current_required)
                                        }
                                        is SetProfilePinResult.Failure -> {
                                            pinOverlayError = context.getString(R.string.profile_pin_save_error)
                                        }
                                    }
                                }
                            }

                            is ProfilePinOverlayState.Unlock -> {
                                viewModel.verifyProfilePin(activePinOverlay.profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = null
                                            selectProfile(activePinOverlay.profile.id)
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                context.getString(R.string.profile_pin_locked, verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_invalid)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForChange -> {
                                viewModel.verifyProfilePin(activePinOverlay.profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = ProfilePinOverlayState.Set(
                                                profile = activePinOverlay.profile,
                                                currentPin = pin
                                            )
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                context.getString(R.string.profile_pin_locked, verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_incorrect)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForRemove -> {
                                viewModel.clearProfilePin(
                                    profileId = activePinOverlay.profile.id,
                                    currentPin = pin
                                ) { success ->
                                    if (success) {
                                        pinOverlayError = null
                                        pinOverlayState = null
                                        profileActionMessage = context.getString(R.string.profile_pin_lock_removed_for_profile, activePinOverlay.profile.name)
                                    } else {
                                        pinOverlayError = context.getString(R.string.profile_pin_incorrect)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForDelete -> {
                                viewModel.verifyProfilePin(activePinOverlay.profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = null
                                            profileToDelete = activePinOverlay.profile
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                context.getString(R.string.profile_pin_locked, verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_incorrect)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }

        // Create Profile Overlay
        AnimatedVisibility(
            visibleState = createOverlayVisibility,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150))
        ) {
            CreateProfileOverlay(
                profiles = profiles,
                avatarCatalog = avatarCatalog,
                isCreating = isCreating,
                onDismiss = { if (!isCreating) showCreateProfile = false },
                onCreateProfile = { name, colorHex, avatarId, copyFromProfileId, copyProviderCredentials, keepMatched ->
                    viewModel.createProfile(
                        name = name,
                        avatarColorHex = colorHex,
                        avatarId = avatarId,
                        copyFromProfileId = copyFromProfileId,
                        copyProviderCredentials = copyProviderCredentials,
                        keepMatched = keepMatched
                    ) { result ->
                        when (result) {
                            is CreateProfileResult.Created -> {
                                showCreateProfile = false
                                val sourceName = profiles.firstOrNull { it.id == copyFromProfileId }?.name
                                if (result.settingsCopyResult?.isSuccess == true && sourceName != null) {
                                    profileActionMessage = context.getString(
                                        R.string.profile_copy_settings_created_success,
                                        sourceName
                                    )
                                } else if (result.settingsCopyResult?.isFailure == true) {
                                    profileActionMessage = context.getString(
                                        R.string.profile_copy_settings_created_error
                                    )
                                }
                            }
                            CreateProfileResult.Failed -> {
                                profileActionMessage = context.getString(R.string.profile_create_error)
                            }
                        }
                    }
                }
            )
        }

        // Edit Profile Overlay
        profileToEdit?.let { profile ->
            EditProfileOverlay(
                profile = profile,
                avatarCatalog = avatarCatalog,
                profileBackgroundCatalog = profileBackgroundCatalog,
                hasProfileBackgroundAccess = hasProfileBackgroundAccess,
                isSaving = isSaving,
                avatarUrlResolver = { avatarId -> viewModel.getAvatarImageUrl(avatarId) },
                onDismiss = { profileToEdit = null },
                onSaveProfile = { updated ->
                    viewModel.updateProfile(updated)
                    profileToEdit = null
                }
            )
        }

        LaunchedEffect(profileActionMessage) {
            if (profileActionMessage != null) {
                delay(2600)
                profileActionMessage = null
            }
        }

        AnimatedVisibility(
            visible = profileActionMessage != null,
            enter = fadeIn(tween(NuvioMotion.tokens.durations.fast)),
            exit = fadeOut(tween(NuvioMotion.tokens.durations.fast)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            profileActionMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .padding(bottom = 34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(
                            width = NuvioTheme.spacing.hairline,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = NuvioTheme.spacing.xl, vertical = 14.dp)
                ) {
                    Text(
                        text = message,
                        color = NuvioTheme.colors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Long-press options dialog (Edit / Delete)
        longPressedProfile?.let { profile ->
            val primaryDialogFocusRequester = remember(profile.id) { FocusRequester() }
            LaunchedEffect(profile.id) {
                repeat(2) { withFrameNanos { } }
                runCatching { primaryDialogFocusRequester.requestFocus() }
            }
            NuvioDialog(
                onDismiss = { longPressedProfile = null },
                title = stringResource(R.string.profile_selection_options_title),
                width = 360.dp,
                suppressFirstKeyUp = suppressOptionsDialogFirstKeyUp
            ) {
                com.nuvio.tv.mobile.MobileButton(
                    onClick = {
                        longPressedProfile = null
                        profileToEdit = profile
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryDialogFocusRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                ) {
                    Text(stringResource(R.string.profile_edit_label))
                }

                if (profiles.size > 1) {
                    com.nuvio.tv.mobile.MobileButton(
                        onClick = {
                            longPressedProfile = null
                            settingsCopyError = null
                            settingsCopyTarget = profile
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_copy_settings_label))
                    }
                }

                // Matched profiles (kept the same as each other).
                val matchedWith = profileMatchGroups.firstOrNull { profile.id in it }
                    ?.let { group -> profiles.filter { it.id in group && it.id != profile.id } }
                    .orEmpty()
                if (matchedWith.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.profile_matched_with,
                            matchedWith.joinToString(", ") { it.name }
                        ),
                        color = NuvioTheme.colors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    com.nuvio.tv.mobile.MobileButton(
                        onClick = {
                            longPressedProfile = null
                            viewModel.stopMatching(profile.id)
                            profileActionMessage = context.getString(
                                R.string.profile_stopped_matching,
                                profile.name
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_stop_matching))
                    }
                }

                com.nuvio.tv.mobile.MobileButton(
                    onClick = {
                        longPressedProfile = null
                        pinOverlayError = null
                        pinOverlayState = if (profilePinEnabled[profile.id] == true) {
                            ProfilePinOverlayState.VerifyCurrentForChange(profile)
                        } else {
                            ProfilePinOverlayState.Set(profile)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                ) {
                    Text(
                        if (profilePinEnabled[profile.id] == true) {
                            stringResource(R.string.profile_pin_change)
                        } else {
                            stringResource(R.string.profile_pin_set)
                        }
                    )
                }

                if (profilePinEnabled[profile.id] == true) {
                    com.nuvio.tv.mobile.MobileButton(
                        onClick = {
                            longPressedProfile = null
                            pinOverlayError = null
                            pinOverlayState = ProfilePinOverlayState.VerifyCurrentForRemove(profile)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_pin_remove))
                    }
                }

                if (!profile.isPrimary) {
                    com.nuvio.tv.mobile.MobileButton(
                        onClick = {
                            longPressedProfile = null
                            if (profilePinEnabled[profile.id] == true) {
                                pinOverlayError = null
                                pinOverlayState = ProfilePinOverlayState.VerifyCurrentForDelete(profile)
                            } else {
                                profileToDelete = profile
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = Color(0xFF4A2323),
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_delete))
                    }
                }
            }
        }

        settingsCopyTarget?.let { targetProfile ->
            CopyProfileSettingsDialog(
                profiles = profiles,
                targetProfile = targetProfile,
                isCopying = isCopyingSettings,
                errorMessage = settingsCopyError,
                onDismiss = {
                    settingsCopyError = null
                    settingsCopyTarget = null
                },
                onChooseSettings = if (screenMode == ProfileSelectionMode.Management && onBackPress != null && activeProfileId == 1) {
                    {
                        settingsCopyError = null
                        settingsCopyTarget = null
                        com.nuvio.tv.settings.sharing.SharingLaunch.copyTarget = targetProfile.id
                        com.nuvio.tv.settings.sharing.SharingLaunch.pending.value = com.nuvio.tv.settings.sharing.SharingLaunch.Mode.COPY
                        onBackPress()
                    }
                } else null,
                onCopy = { sourceProfileId, copyProviderCredentials, copyLiveTv, keepMatched ->
                    settingsCopyError = null
                    val sourceName = profiles.firstOrNull { it.id == sourceProfileId }?.name.orEmpty()
                    viewModel.copyProfileSettings(
                        sourceProfileId = sourceProfileId,
                        targetProfileId = targetProfile.id,
                        copyProviderCredentials = copyProviderCredentials,
                        copyLiveTv = copyLiveTv,
                        keepMatched = keepMatched
                    ) { result ->
                        if (result.isSuccess) {
                            settingsCopyTarget = null
                            profileActionMessage = context.getString(
                                R.string.profile_copy_settings_success,
                                sourceName,
                                targetProfile.name
                            )
                        } else {
                            settingsCopyError = context.getString(R.string.profile_copy_settings_error)
                        }
                    }
                }
            )
        }

        // Delete confirmation dialog
        profileToDelete?.let { profile ->
            val primaryDialogFocusRequester = remember(profile.id) { FocusRequester() }
            LaunchedEffect(profile.id) {
                repeat(2) { withFrameNanos { } }
                runCatching { primaryDialogFocusRequester.requestFocus() }
            }
            NuvioDialog(
                onDismiss = { profileToDelete = null },
                title = stringResource(R.string.profile_delete_confirm_title),
                subtitle = stringResource(R.string.profile_delete_confirm_subtitle),
                width = 420.dp,
                suppressFirstKeyUp = false
            ) {
                com.nuvio.tv.mobile.MobileButton(
                    onClick = {
                        viewModel.deleteProfile(profile.id)
                        profileToDelete = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryDialogFocusRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0xFF4A2323),
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                ) {
                    Text(stringResource(R.string.profile_delete_btn))
                }
            }
        }
    }
}

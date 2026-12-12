package com.example.nhentai.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.nhentai.R
import com.example.nhentai.data.preferences.AppLanguage
import com.example.nhentai.data.preferences.StorageLimit
import com.example.nhentai.data.preferences.ThemeMode
import com.example.nhentai.data.storage.DiskCacheConstraintSource
import com.example.nhentai.domain.model.Language
import com.example.nhentai.domain.model.PageOperator
import com.example.nhentai.domain.model.TagKind
import com.example.nhentai.domain.model.UploadedRange
import com.example.nhentai.domain.repository.GallerySortOrder

/*
 * Every enum the UI has to *name*, mapped to a string resource.
 *
 * The enums keep their English `label` fields on purpose. They live in `domain`
 * and `data`, where a dependency on `R` would be backwards: a unit test that
 * asserts on a label would then need an Android context, and the search query
 * builders that read some of these values would stop being pure functions. The
 * translation therefore belongs here, at the one layer that is allowed to know
 * about resources.
 *
 * All of them are `@Composable` and take no argument beyond the receiver, so a
 * call site reads `kind.displayLabel()` and the locale is picked up from
 * `LocalConfiguration` exactly as `stringResource` elsewhere does.
 */

/** Header for a group of tags on the detail screen. */
@Composable
fun TagKind.displayLabel(): String = stringResource(
    when (this) {
        TagKind.ARTIST -> R.string.tag_kind_artist
        TagKind.GROUP -> R.string.tag_kind_group
        TagKind.PARODY -> R.string.tag_kind_parody
        TagKind.CHARACTER -> R.string.tag_kind_character
        TagKind.LANGUAGE -> R.string.tag_kind_language
        TagKind.CATEGORY -> R.string.tag_kind_category
        TagKind.TAG -> R.string.tag_kind_tag
        TagKind.UNKNOWN -> R.string.tag_kind_other
    },
)

/** Name of a gallery's language, in the filter sheet and the language picker. */
@Composable
fun Language.displayLabel(): String = stringResource(
    when (this) {
        Language.ENGLISH -> R.string.lang_english
        Language.JAPANESE -> R.string.lang_japanese
        Language.CHINESE -> R.string.lang_chinese
        Language.ARABIC -> R.string.lang_arabic
        Language.CZECH -> R.string.lang_czech
        Language.TURKISH -> R.string.lang_turkish
        Language.UKRAINIAN -> R.string.lang_ukrainian
        Language.GREEK -> R.string.lang_greek
        Language.ROMANIAN -> R.string.lang_romanian
        Language.HEBREW -> R.string.lang_hebrew
        Language.KHMER -> R.string.lang_khmer
        Language.TEXTLESS -> R.string.lang_textless
        Language.TEXTLESS_NARRATIVE -> R.string.lang_textless_narrative
        Language.TRANSLATED -> R.string.lang_translated
    },
)

/** Light / dark / follow-the-device chip. */
@Composable
fun ThemeMode.displayLabel(): String = stringResource(
    when (this) {
        ThemeMode.System -> R.string.theme_mode_system
        ThemeMode.Light -> R.string.theme_mode_light
        ThemeMode.Dark -> R.string.theme_mode_dark
    },
)

/**
 * The storage cap chip.
 *
 * The sizes themselves ("2 GB", "512 MB") read the same in both languages, but
 * "Unlimited" does not -- and a row of chips where one label stays English in a
 * Chinese UI is exactly the kind of hole a translation is for.
 */
@Composable
fun StorageLimit.displayLabel(): String = stringResource(
    when (this) {
        StorageLimit.MB512 -> R.string.storage_limit_512mb
        StorageLimit.GB1 -> R.string.storage_limit_1gb
        StorageLimit.GB2 -> R.string.storage_limit_2gb
        StorageLimit.GB4 -> R.string.storage_limit_4gb
        StorageLimit.GB6 -> R.string.storage_limit_6gb
        StorageLimit.GB10 -> R.string.storage_limit_10gb
        StorageLimit.Unlimited -> R.string.storage_limit_unlimited
    },
)

/** Human-readable explanation of which limit currently caps the image disk cache. */
@Composable
fun DiskCacheConstraintSource.displayLabel(): String = stringResource(
    when (this) {
        DiskCacheConstraintSource.ConfiguredStorageLimit -> R.string.cache_constraint_configured_limit
        DiskCacheConstraintSource.UnlimitedCeiling -> R.string.cache_constraint_unlimited_ceiling
        DiskCacheConstraintSource.RemainingStorageQuota -> R.string.cache_constraint_remaining_quota
        DiskCacheConstraintSource.MinimumFloor -> R.string.cache_constraint_minimum_floor
        DiskCacheConstraintSource.DeviceTotalSpace -> R.string.cache_constraint_device_total_space
        DiskCacheConstraintSource.DeviceFreeSpace -> R.string.cache_constraint_device_free_space
    },
)

/**
 * Upload-age option in the filter sheet.
 *
 * Three rungs, all of whose amounts the server actually honours -- see the note on
 * [UploadedRange] for why nothing with an amount of 1 is offered.
 */
@Composable
fun UploadedRange.displayLabel(): String = stringResource(
    when (this) {
        UploadedRange.Days3 -> R.string.uploaded_past_3_days
        UploadedRange.Months3 -> R.string.uploaded_past_3_months
        UploadedRange.Months6 -> R.string.uploaded_past_6_months
    },
)

/**
 * The comparison chip in the page-count picker.
 *
 * `=` and `<` are symbols and stay as they are; only the range option is a word.
 */
@Composable
fun PageOperator.displayLabel(): String = when (this) {
    PageOperator.Range -> stringResource(R.string.filter_pages_range)
    else -> label
}

/**
 * Sort option in the feed filter sheet.
 *
 * The sheet says "This week" / "This month" because it has room for a full
 * phrase; the search screen's pill row uses the same five options in a narrower
 * space and says "Week" / "Month". Two resources rather than one shortened label,
 * so neither has to compromise.
 */
@Composable
fun GallerySortOrder.feedLabel(): String = stringResource(
    when (this) {
        GallerySortOrder.DATE -> R.string.sort_newest
        GallerySortOrder.POPULAR_TODAY -> R.string.sort_today
        GallerySortOrder.POPULAR_WEEK -> R.string.sort_week
        GallerySortOrder.POPULAR_MONTH -> R.string.sort_month
        GallerySortOrder.POPULAR -> R.string.sort_all_time
    },
)

/** The same five options, abbreviated for the search screen's chip row. */
@Composable
fun GallerySortOrder.searchLabel(): String = stringResource(
    when (this) {
        GallerySortOrder.DATE -> R.string.sort_newest
        GallerySortOrder.POPULAR_TODAY -> R.string.sort_today
        GallerySortOrder.POPULAR_WEEK -> R.string.sort_week_short
        GallerySortOrder.POPULAR_MONTH -> R.string.sort_month_short
        // "All time" does not fit beside four other chips plus the search
        // button on a phone width; "All" says the same thing in the one place
        // where there is no room to say it, and the full phrase is still used in
        // the feed filter sheet where there is.
        GallerySortOrder.POPULAR -> R.string.sort_all_time_short
    },
)

/**
 * The interface-language chip.
 *
 * Not a resource: each option is deliberately shown in its own language, so the
 * English chip says "English" in every locale and the Chinese one says "中文".
 */
fun AppLanguage.displayLabel(): String = displayName

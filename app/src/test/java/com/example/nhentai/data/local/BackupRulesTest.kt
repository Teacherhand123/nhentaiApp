package com.example.nhentai.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pins the credentials exclusion in both backup rule files.
 *
 * # Why this needs a test at all
 *
 * `res/xml/data_extraction_rules.xml` and `res/xml/backup_rules.xml` name the
 * token store's file by path, and that path is derived from
 * [AUTH_TOKEN_STORE_NAME]. Nothing in the compiler connects the two: renaming the
 * DataStore leaves both files syntactically valid, excludes a file that no longer
 * exists, and silently starts uploading the account's refresh token to cloud
 * backup and to any new phone it is transferred to.
 *
 * The failure is invisible in every other way -- the app works, the backup
 * "succeeds", and the only symptom is a credential on a disk it should never have
 * reached. So the rename is made to fail here instead.
 *
 * # Why the files are read as text
 *
 * These are static configuration read by the platform's backup agent, not by this
 * app's code. Parsing them would need an Android context and a resource id, which
 * a unit test does not have (`unitTests.isReturnDefaultValues` only stubs the
 * `android.util.Log`-shaped calls); reading the source file is honest about what
 * is being checked -- the literal text the platform will see in the APK.
 */
class BackupRulesTest {

    private val rulesDir = File("src/main/res/xml")

    private val expectedExclusion = "datastore/$AUTH_TOKEN_STORE_NAME.preferences_pb"

    /**
     * The whole `datastore/` directory must no longer be excluded.
     *
     * That was the original rule, and it protected the tokens by also excluding
     * every setting -- which lives in the same directory. Both halves are asserted
     * because either one alone would pass a weaker version of this file's intent.
     */
    @Test
    fun `data extraction rules exclude the token file and not the whole directory`() {
        val xml = File(rulesDir, "data_extraction_rules.xml").readText()

        assertTrue(
            "data_extraction_rules.xml must exclude $expectedExclusion",
            xml.contains(expectedExclusion),
        )
        assertFalse(
            "data_extraction_rules.xml must not exclude the whole datastore directory, " +
                "because that also excludes every setting",
            xml.contains("path=\"datastore/\""),
        )
    }

    /** The pre-API-31 equivalent has to say the same thing. */
    @Test
    fun `backup rules exclude the token file and not the whole directory`() {
        val xml = File(rulesDir, "backup_rules.xml").readText()

        assertTrue(
            "backup_rules.xml must exclude $expectedExclusion",
            xml.contains(expectedExclusion),
        )
        assertFalse(
            "backup_rules.xml must not exclude the whole datastore directory",
            xml.contains("path=\"datastore/\""),
        )
    }

    /**
     * Both files must carry the exclusion, not just one.
     *
     * Android reads `dataExtractionRules` from API 31 and `fullBackupContent`
     * below it, so a rule added to one file only applies to part of the supported
     * range -- and the older devices are the ones most likely to do a device
     * transfer.
     */
    @Test
    fun `both rule files exclude the same token file`() {
        val modern = File(rulesDir, "data_extraction_rules.xml").readText()
        val legacy = File(rulesDir, "backup_rules.xml").readText()

        assertTrue(modern.contains(expectedExclusion))
        assertTrue(legacy.contains(expectedExclusion))
    }
}

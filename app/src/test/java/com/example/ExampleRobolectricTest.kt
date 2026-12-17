package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiDishImageGenerator
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderPrefs
import com.example.ai.AiProviderPreset
import com.example.ai.AiRecipeGenerator
import com.example.ai.ParsedImagePayload
import com.example.data.AppUpdateChecker
import com.example.data.CookingLog
import com.example.data.Recipe
import com.example.data.RecipeBackupCodec
import com.example.data.RecipeCategory
import com.example.data.RecipeDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("私房味记", appName)
    }

    @Test
    fun `ai provider prefs round trip`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saved = AiProviderConfig(
            presetId = AiProviderPreset.QWEN.id,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            apiKey = "sk-test-qwen-123456",
            modelName = "qwen-max"
        )
        AiProviderPrefs.save(context, saved)
        val loaded = AiProviderPrefs.load(context)
        assertEquals(AiProviderPreset.QWEN.id, loaded.presetId)
        assertEquals("qwen-max", loaded.modelName)
        assertEquals("", loaded.imageModelName)
        assertEquals("sk-test-qwen-123456", loaded.apiKey)
        assertTrue(loaded.isConfigured)

        AiProviderPrefs.save(
            context,
            AiProviderConfig(
                presetId = AiProviderPreset.ZHIPU.id,
                apiKey = "zhipu-key-123456",
                imageModelName = "cogview-4"
            )
        )
        val loadedZhipu = AiProviderPrefs.load(context)
        assertEquals("cogview-4", loadedZhipu.effectiveImageModel())
    }

    @Test
    fun `ai recipe generator parses structured json`() {
        val rawJson = """
            {
              "title": "电煮锅番茄牛腩",
              "summary": "酸甜浓郁，宿舍小电锅也能炖软烂。",
              "category": "HOME_COOKING",
              "difficulty": "EASY",
              "cookTimeMinutes": 45,
              "servings": 2,
              "ingredients": ["牛腩 350g", "番茄 2个", "生抽 2勺"],
              "steps": ["1. 牛腩冷水焯水 3 分钟捞出。", "2. 番茄炒出汁加牛腩小火焖 35 分钟。"],
              "keyTips": "全程加开水，肉质更嫩。"
            }
        """.trimIndent()

        val draft = AiRecipeGenerator.parseStructuredRecipeJson(rawJson, fallbackServings = 2)
        assertEquals("电煮锅番茄牛腩", draft.title)
        assertEquals(RecipeCategory.HOME_COOKING, draft.category)
        assertEquals(RecipeDifficulty.EASY, draft.difficulty)
        assertEquals(45, draft.cookTimeMinutes)
        assertEquals(2, draft.servings)
        assertEquals(3, draft.ingredients.size)
        assertEquals("牛腩冷水焯水 3 分钟捞出。", draft.steps.first())
    }

    @Test
    fun `backup codec supports v2 zip entries and legacy v1 json`() {
        val recipe = Recipe(
            id = "r1",
            title = "红烧排骨",
            ingredients = listOf("猪肋排 500g"),
            steps = listOf("小火慢炖 40 分钟。")
        )
        val log = CookingLog(
            id = "l1",
            recipeId = "r1",
            recipeTitle = "红烧排骨",
            rating = 5L,
            whatWorked = "色泽红亮"
        )

        val v2Json = RecipeBackupCodec.exportToJson(
            recipes = listOf(recipe),
            logs = listOf(log),
            format = "zip_full",
            recipeImageEntries = mapOf("r1" to "images/img_r1.webp"),
            logImageEntries = mapOf("l1" to "images/img_l1.webp"),
            recipeVideoEntries = mapOf("r1" to "videos/vid_r1.mp4")
        )
        val restoredV2 = RecipeBackupCodec.parseBackupJson(
            rawJson = v2Json,
            imageEntryToPath = mapOf(
                "images/img_r1.webp" to "images/restored_r1.webp",
                "images/img_l1.webp" to "images/restored_l1.webp"
            ),
            videoEntryToPath = mapOf("videos/vid_r1.mp4" to "/data/user/0/app/files/recipe_videos/vid_r1.mp4")
        ).getOrThrow()

        assertEquals("images/restored_r1.webp", restoredV2.recipes.first().coverImagePath)
        assertNull(restoredV2.recipes.first().coverImageBase64)
        assertEquals("/data/user/0/app/files/recipe_videos/vid_r1.mp4", restoredV2.recipes.first().localVideoPath)
        assertEquals("images/restored_l1.webp", restoredV2.logs.first().photoPath)

        val legacyV1 = """
            {
              "app": "私房味记",
              "schemaVersion": 1,
              "recipes": [
                {
                  "id": "r_old",
                  "title": "清炒时蔬",
                  "ingredients": ["菜心 300g"],
                  "steps": ["大火快炒 2 分钟"],
                  "coverImageBase64": "AQID"
                }
              ],
              "cookingLogs": []
            }
        """.trimIndent()
        val restoredV1 = RecipeBackupCodec.parseBackupJson(legacyV1).getOrThrow()
        assertEquals("清炒时蔬", restoredV1.recipes.first().title)
        assertEquals("AQID", restoredV1.recipes.first().coverImageBase64)
        assertEquals("", restoredV1.recipes.first().coverImagePath)
        assertFalse(restoredV1.recipes.first().favorite)
    }

    @Test
    fun `app update checker parses version meta json`() {
        val meta = AppUpdateChecker.parseVersionMetaJson(
            """{"versionCode":6,"versionName":"1.5","changelog":"升级测试"}"""
        )
        assertNotNull(meta)
        assertEquals(6, meta!!.versionCode)
        assertEquals("1.5", meta.versionName)
        assertEquals("升级测试", meta.changelog)
    }

    @Test
    fun `dish image generator builds payloads and extracts url or base64`() {
        val zhipuJson = AiDishImageGenerator.buildRequestJson(
            endpointUrl = "https://open.bigmodel.cn/api/paas/v4/images/generations",
            imageModel = "cogview-3-flash",
            prompt = "红烧肉"
        )
        assertEquals("cogview-3-flash", zhipuJson.getString("model"))
        assertEquals("1152x864", zhipuJson.getString("size"))

        val siliconJson = AiDishImageGenerator.buildRequestJson(
            endpointUrl = "https://api.siliconflow.cn/v1/images/generations",
            imageModel = "Kwai-Kolors/Kolors",
            prompt = "番茄炒蛋"
        )
        assertEquals("Kwai-Kolors/Kolors", siliconJson.getString("model"))
        assertEquals("1024x1024", siliconJson.getString("image_size"))
        assertEquals(1, siliconJson.getInt("batch_size"))

        val urlPayload = AiDishImageGenerator.extractImagePayload(
            """{"created":1700000000,"data":[{"url":"https://cdn.bigmodel.cn/dish.png"}]}"""
        )
        assertTrue(urlPayload is ParsedImagePayload.RemoteUrl)
        assertEquals(
            "https://cdn.bigmodel.cn/dish.png",
            (urlPayload as ParsedImagePayload.RemoteUrl).url
        )

        val b64Payload = AiDishImageGenerator.extractImagePayload(
            """{"data":[{"b64_json":"data:image/png;base64,AQID"}]}"""
        )
        assertTrue(b64Payload is ParsedImagePayload.Base64Data)
        assertEquals(
            "data:image/png;base64,AQID",
            (b64Payload as ParsedImagePayload.Base64Data).base64
        )
    }
}

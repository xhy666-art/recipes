package com.example

import com.example.ai.AiDishImageGenerator
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderPreset
import com.example.ai.AiRecipeGenerator
import com.example.ai.DishImageRequest
import com.example.ai.DishImageStyle
import com.example.data.AppUpdateChecker
import com.example.data.CookingIngredientDensity
import com.example.data.KitchenAppliance
import com.example.data.KitchenToolsEngine
import com.example.data.KitchenUnit
import com.example.data.Recipe
import com.example.data.RecipeBackupCodec
import com.example.data.RecipeCategory
import com.example.data.RecipeDifficulty
import com.example.data.RecipeMealPlanSelection
import com.example.data.RecipeTextImporter
import com.example.data.RecipeVideoHelper
import com.example.data.ShoppingListEngine
import com.example.data.SimHeatLevel
import com.example.data.VirtualKitchenEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeToolsTest {

    @Test
    fun parseStructuredAiPromptOutput() {
        val text = """
            菜名：可乐鸡翅
            简介：色泽红亮、咸甜适口，孩子最爱的家常硬菜。
            分类：家常小炒
            难度：新手友好
            用时：30
            份量：3

            食材：
            - 鸡翅中 12个
            - 可乐 330ml
            - 生抽 2勺
            - 老抽 0.5勺

            步骤：
            1. 鸡翅两面划刀，冷水下锅加料酒焯水 3 分钟捞出沥干。
            2. 少油煎至两面金黄，倒入可乐与生抽中小火焖煮 15 分钟。
            3. 大火收汁 3 分钟至浓稠挂壁即可出锅。

            私房秘诀：
            最后收汁时不停翻动，防止糖分焦糊。
        """.trimIndent()

        val draft = RecipeTextImporter.parse(text)
        assertNotNull(draft)
        assertEquals("可乐鸡翅", draft!!.title)
        assertEquals(RecipeCategory.HOME_COOKING, draft.category)
        assertEquals(RecipeDifficulty.EASY, draft.difficulty)
        assertEquals(30, draft.cookTimeMinutes)
        assertEquals(3, draft.servings)
        assertEquals(4, draft.ingredients.size)
        assertEquals(3, draft.steps.size)
        assertTrue(draft.keyTips.contains("不停翻动"))
    }

    @Test
    fun parseMarkdownAndSocialNotes() {
        val text = """
            # 番茄肥牛锅
            【用时】25分钟
            【份量】2-3人份
            【食材】
            • 肥牛卷 300g
            • 番茄 2个
            • 金针菇 1把
            【做法】
            1、番茄去皮切丁，炒出浓稠番茄汁。
            2、加热水煮沸 5 分钟后下金针菇和肥牛卷，煮熟即可。
            【小贴士】肥牛提前焯水去浮沫更清亮。
        """.trimIndent()

        val draft = RecipeTextImporter.parse(text)
        assertNotNull(draft)
        assertEquals("番茄肥牛锅", draft!!.title)
        assertEquals(25, draft.cookTimeMinutes)
        assertEquals(3, draft.servings)
        assertEquals(3, draft.ingredients.size)
        assertEquals(2, draft.steps.size)
        assertTrue(draft.keyTips.contains("焯水"))
    }

    @Test
    fun kitchenEngineScalesIngredientsAndExtractsTimers() {
        val scaled = KitchenToolsEngine.scaleIngredientLine("五花肉 500g，切成 2cm 见方", 1.5)
        assertTrue(scaled.contains("750g"))
        assertTrue(scaled.contains("2cm"))

        val timers = KitchenToolsEngine.extractStepTimers("先大火煮沸 3 分钟，再转小火慢炖半小时")
        assertEquals(setOf(180, 1800), timers.map { it.totalSeconds }.toSet())

        val converted = KitchenToolsEngine.convertUnit(
            amount = 2.0,
            fromUnit = KitchenUnit.TABLESPOON,
            density = CookingIngredientDensity.WATER
        )
        val grams = converted.first { it.unit == KitchenUnit.GRAM }.formattedValue
        assertEquals("30", grams)
    }

    @Test
    fun shoppingListEngineMergesDuplicateIngredientsAcrossDishes() {
        val braised = Recipe(
            id = "r1",
            title = "红烧肉",
            servings = 2,
            ingredients = listOf("五花肉 500g", "生抽 2勺 · 料酒 2勺")
        )
        val shrimp = Recipe(
            id = "r2",
            title = "蒜蓉蒸虾",
            servings = 2,
            ingredients = listOf("基围虾 12只", "生抽 1勺")
        )

        val merged = ShoppingListEngine.buildMergedItems(
            listOf(
                RecipeMealPlanSelection(braised, targetServings = 4), // 2x -> 生抽 4勺, 五花肉 1000g
                RecipeMealPlanSelection(shrimp, targetServings = 2)   // 1x -> 生抽 1勺
            )
        )

        val soy = merged.firstOrNull { it.name == "生抽" }
        assertNotNull(soy)
        assertEquals("5勺", soy!!.amountLabel)
        assertEquals("红烧肉、蒜蓉蒸虾", soy.sourceDishes)

        val pork = merged.firstOrNull { it.name == "五花肉" }
        assertNotNull(pork)
        assertEquals("1000g", pork!!.amountLabel)
    }

    @Test
    fun shareTextRoundTripsBackIntoRecipeTextImporter() {
        val original = Recipe(
            id = "r1",
            title = "香煎三文鱼",
            category = RecipeCategory.QUICK_MEAL.name,
            difficulty = RecipeDifficulty.EASY.name,
            cookTimeMinutes = 15,
            servings = 2,
            summary = "外酥里嫩，黑椒柠檬清香。",
            ingredients = listOf("三文鱼 200g", "黄油 10g"),
            steps = listOf("厨房纸吸干表面水分，两面撒盐和黑胡椒。", "中小火每面煎 2 分钟至金黄即可。"),
            keyTips = "鱼皮朝下先煎出油脂更香脆。"
        )
        val shared = RecipeBackupCodec.formatRecipeForShare(original, targetServings = 4)
        val reimported = RecipeTextImporter.parse(shared)
        assertNotNull(reimported)
        assertEquals("香煎三文鱼", reimported!!.title)
        assertEquals(4, reimported.servings)
        assertTrue(reimported.ingredients.any { it.contains("400g") })
        assertEquals(2, reimported.steps.size)
    }

    @Test
    fun virtualKitchenSuggestsApplianceSubstitutionsAndBuildsPlan() {
        val bakedAndSteamed = Recipe(
            id = "r_vk",
            title = "蒜蓉烤鸡翅拼蒸蛋",
            ingredients = listOf("鸡翅 8个", "蒜蓉 2勺", "鸡蛋 2个"),
            steps = listOf(
                "鸡翅洗净划刀，加入蒜蓉腌制 15 分钟备用。",
                "烤箱预热 200 度上下火烘烤 18 分钟至金黄。",
                "鸡蛋打散加水，上锅蒸 10 分钟即可出锅。"
            )
        )

        val limitedGear = setOf(KitchenAppliance.AIR_FRYER, KitchenAppliance.RICE_COOKER)
        val fit = VirtualKitchenEngine.analyzeEquipmentFit(bakedAndSteamed, limitedGear)
        assertFalse(fit.directMatch)
        assertTrue(fit.substitutions.any { it.requiredDevice == "烤箱" && it.substituteTitle.contains("空气炸锅") })
        assertTrue(fit.substitutions.any { it.requiredDevice == "蒸锅" && it.substituteTitle.contains("电饭煲") })

        val plan = VirtualKitchenEngine.buildSimulationPlan(bakedAndSteamed, limitedGear)
        assertEquals(3, plan.size)
        assertEquals(SimHeatLevel.OFF, plan[0].recommendedHeat)
        assertTrue(plan[0].stepIngredients.any { it.contains("鸡翅") })
        assertNotNull(plan[1].equipmentNote)
        assertNotNull(plan[2].equipmentNote)
    }

    @Test
    fun videoHelperExtractsShareUrlsAndBuildsTutorialLinks() {
        val douyinShare = "3.89 复制打开抖音，看看【王刚红烧肉】 https://v.douyin.com/iR12345/ 很好吃！"
        val extracted = RecipeVideoHelper.extractVideoUrl(douyinShare)
        assertEquals("https://v.douyin.com/iR12345/", extracted)
        assertEquals("抖音短视频", RecipeVideoHelper.detectPlatformLabel(extracted))

        val biliUrl = RecipeVideoHelper.extractVideoUrl("【宫保鸡丁教程】https://b23.tv/abc1234。")
        assertEquals("https://b23.tv/abc1234", biliUrl)
        assertEquals("B站教学视频", RecipeVideoHelper.detectPlatformLabel(biliUrl))

        val searchLinks = RecipeVideoHelper.buildTutorialSearchLinks("宫保鸡丁")
        assertEquals(4, searchLinks.size)
        assertTrue(searchLinks.any { it.id == "bilibili" && it.url.contains("search.bilibili.com") })

        val recipe = Recipe(
            id = "r_vid",
            title = "宫保鸡丁",
            ingredients = listOf("鸡胸肉 250g"),
            steps = listOf("滑油快炒 2 分钟出锅。"),
            videoUrl = biliUrl
        )
        val shared = RecipeBackupCodec.formatRecipeForShare(recipe)
        val reimported = RecipeTextImporter.parse(shared)
        assertNotNull(reimported)
        assertEquals(biliUrl, reimported!!.videoUrl)
    }

    @Test
    fun aiProviderConfigNormalizesEndpointsAndMasksKeys() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            AiProviderConfig(baseUrl = "https://api.deepseek.com/v1").normalizedCompletionsUrl()
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            AiProviderConfig(baseUrl = "https://api.deepseek.com").normalizedCompletionsUrl()
        )
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
            AiProviderConfig(baseUrl = "https://ark.cn-beijing.volces.com/api/v3/").normalizedCompletionsUrl()
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            AiProviderConfig(baseUrl = "https://open.bigmodel.cn/api/paas/v4").normalizedCompletionsUrl()
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            AiProviderConfig(baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai").normalizedCompletionsUrl()
        )
        assertEquals(
            "https://proxy.example.com/custom/v1/chat/completions",
            AiProviderConfig(baseUrl = "https://proxy.example.com/custom/v1/chat/completions").normalizedCompletionsUrl()
        )

        assertEquals("sk-1****abcd", AiProviderConfig(apiKey = "sk-1234567890abcd").maskedApiKey())
        assertEquals("****", AiProviderConfig(apiKey = "short").maskedApiKey())
        assertEquals("", AiProviderConfig(apiKey = "   ").maskedApiKey())
    }

    @Test
    fun aiGeneratorExtractsJsonFromMarkdownAndProse() {
        val fenced = """
            好的，这是为您定制的菜谱：
            ```json
            {
              "title": "香煎蒜蓉鸡胸",
              "steps": ["加\"生抽\"和蒜末腌制 10 分钟", "小火两面各煎 {3} 分钟"]
            }
            ```
            祝您用餐愉快！
        """.trimIndent()
        val extracted = AiRecipeGenerator.extractJsonObject(fenced)
        assertTrue(extracted.startsWith("{"))
        assertTrue(extracted.endsWith("}"))
        assertTrue(extracted.contains("\"title\": \"香煎蒜蓉鸡胸\""))
        assertTrue(extracted.contains("各煎 {3} 分钟"))
    }

    @Test
    fun appUpdateCheckerComparesVersionsAndParsesMetaComment() {
        assertTrue(AppUpdateChecker.isUpdateAvailable(currentVersionCode = 5, remoteVersionCode = 6))
        assertFalse(AppUpdateChecker.isUpdateAvailable(currentVersionCode = 6, remoteVersionCode = 6))
        assertFalse(AppUpdateChecker.isUpdateAvailable(currentVersionCode = 6, remoteVersionCode = 5))

        val body = """
            直接点击下方安装
            <!-- VERSION_META:{"versionCode":6,"versionName":"1.5"} -->
        """.trimIndent()
        assertEquals(
            "{\"versionCode\":6,\"versionName\":\"1.5\"}",
            AppUpdateChecker.extractVersionMetaRaw(body)
        )
        assertEquals("25.2 MB", AppUpdateChecker.formatApkSize(26_396_529L))
        assertEquals("", AppUpdateChecker.formatApkSize(0L))
    }

    @Test
    fun zhipuFreeDefaultAndThinkingToggleWorkAsExpected() {
        val defaults = AiProviderConfig()
        assertEquals(AiProviderPreset.ZHIPU.id, defaults.presetId)
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            defaults.normalizedCompletionsUrl()
        )
        assertEquals("glm-4.7-flash", defaults.modelName)

        assertTrue(
            AiRecipeGenerator.shouldDisableZhipuThinking(
                endpointUrl = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
                modelName = "glm-4.7-flash"
            )
        )
        assertFalse(
            AiRecipeGenerator.shouldDisableZhipuThinking(
                endpointUrl = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
                modelName = "glm-4-flash-250414"
            )
        )
        assertFalse(
            AiRecipeGenerator.shouldDisableZhipuThinking(
                endpointUrl = "https://api.deepseek.com/v1/chat/completions",
                modelName = "glm-4.7-flash"
            )
        )
    }

    @Test
    fun dishImageEndpointModelsAndPromptAreBuiltCorrectly() {
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/images/generations",
            AiProviderConfig().normalizedImagesUrl()
        )
        assertEquals(
            "https://api.siliconflow.cn/v1/images/generations",
            AiProviderConfig(baseUrl = "https://api.siliconflow.cn/v1").normalizedImagesUrl()
        )
        assertEquals(
            "https://api.openai.com/v1/images/generations",
            AiProviderConfig(baseUrl = "https://api.openai.com").normalizedImagesUrl()
        )
        assertEquals(
            "https://proxy.example.com/v1/images/generations",
            AiProviderConfig(baseUrl = "https://proxy.example.com/v1/chat/completions").normalizedImagesUrl()
        )
        assertEquals(
            "https://proxy.example.com/custom/images/generations",
            AiProviderConfig(baseUrl = "https://proxy.example.com/custom/images/generations").normalizedImagesUrl()
        )

        val zhipuDefault = AiProviderConfig()
        assertEquals("cogview-3-flash", zhipuDefault.effectiveImageModel())
        assertTrue(zhipuDefault.isImageGenerationSupported)

        val siliconDefault = AiProviderConfig(presetId = AiProviderPreset.SILICONFLOW.id)
        assertEquals("Kwai-Kolors/Kolors", siliconDefault.effectiveImageModel())
        assertTrue(siliconDefault.isImageGenerationSupported)

        val deepseek = AiProviderConfig(presetId = AiProviderPreset.DEEPSEEK.id)
        assertEquals("", deepseek.effectiveImageModel())
        assertFalse(deepseek.isImageGenerationSupported)

        val zhipuOverride = AiProviderConfig(imageModelName = "cogview-4")
        assertEquals("cogview-4", zhipuOverride.effectiveImageModel())

        val prompt = AiDishImageGenerator.buildDishImagePrompt(
            DishImageRequest(
                title = "宫保鸡丁",
                summary = "麻辣鲜香嫩滑",
                category = RecipeCategory.HOME_COOKING,
                ingredients = listOf("鸡胸肉 250g", "花生米 50g"),
                style = DishImageStyle.EDITORIAL,
                customHint = "白瓷圆盘盛装"
            )
        )
        assertTrue(prompt.contains("宫保鸡丁"))
        assertTrue(prompt.contains("家常小炒"))
        assertTrue(prompt.contains("鸡胸肉 250g"))
        assertTrue(prompt.contains("白瓷圆盘盛装"))
        assertTrue(prompt.contains("商业静物摄影"))
        assertTrue(prompt.contains("无任何文字和水印"))
    }
}

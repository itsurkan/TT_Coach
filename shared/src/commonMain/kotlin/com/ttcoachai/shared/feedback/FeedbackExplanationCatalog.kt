package com.ttcoachai.shared.feedback

import com.ttcoachai.shared.drill.FeedbackLang
import com.ttcoachai.shared.models.CorrectionType

/**
 * "Why was this flagged?" content for the tap-to-explain bottom sheet on the
 * training screen. Distinct from [com.ttcoachai.shared.drill.FeedbackMessageCatalog]
 * (the short live coaching cue) — this is the longer, on-demand explanation a
 * player sees after tapping a feedback row: what the metric measures, why it
 * matters for the stroke, and how to fix it.
 *
 * Terminology matches the existing Android correction-type strings
 * (`correction_wrist_angle`, `correction_body_rotation`, `correction_follow_through`,
 * `correction_contact_height`, `correction_elbow_position`, `correction_stroke_speed`
 * in app/src/main/res/values{,-uk}/strings.xml) so the sheet doesn't introduce
 * conflicting vocabulary.
 *
 * Lives in shared/commonMain (zero external deps, no java.* imports) so the same
 * content serves Android now and iOS later.
 */
data class FeedbackExplanation(
    val title: String,
    val whatItChecks: String,
    val whyItMatters: String,
    val howToFix: String
)

object FeedbackExplanationCatalog {

    fun explain(type: CorrectionType, lang: FeedbackLang): FeedbackExplanation =
        TABLE.getValue(type).getValue(lang)

    private val TABLE: Map<CorrectionType, Map<FeedbackLang, FeedbackExplanation>> = mapOf(
        CorrectionType.WRIST to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Wrist Angle",
                whatItChecks = "How bent or straight your wrist is at the moment of contact with the ball.",
                whyItMatters = "A wrist that collapses or over-flexes at contact costs you racket control and consistency — the ball leaves at an unpredictable angle instead of the one you intended.",
                howToFix = "Keep the wrist firm and roughly in line with your forearm through contact, like it's an extension of it — let the arm and body generate the swing, not a flick of the wrist."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Кут зап'ястя",
                whatItChecks = "Наскільки зігнуте або пряме твоє зап'ястя в момент контакту з м'ячем.",
                whyItMatters = "Якщо зап'ястя провалюється або згинається занадто сильно в момент удару, ти втрачаєш контроль над ракеткою — м'яч летить у непередбачуваному напрямку.",
                howToFix = "Тримай зап'ястя жорстким і приблизно на одній лінії з передпліччям протягом усього удару — уяви, що це його продовження. Швидкість дає рух руки й корпусу, а не змах зап'ястям."
            )
        ),
        CorrectionType.BODY_ROTATION to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Rotation",
                whatItChecks = "From the side: how far your shoulders turn from the deepest backswing to the finish of the stroke. It is an estimate, so you are only told when the turn is too small.",
                whyItMatters = "Rotation is where a forehand's power actually comes from — an arm-only swing with little turn feels weak and inconsistent, and it makes timing much harder to repeat.",
                howToFix = "Turn your shoulders and hips together on the backswing like winding a spring, then unwind them into the shot — let the turn drive the racket instead of just swinging with the arm."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Скрутка",
                whatItChecks = "Збоку: наскільки повертаються твої плечі від найглибшого замаху до кінця удару. Це приблизна оцінка, тому підказка буває лише тоді, коли повороту замало.",
                whyItMatters = "Саме ротація дає силу форхенду — удар лише рукою без повороту корпусу виходить слабким і нестабільним, і його набагато важче повторювати однаково.",
                howToFix = "На замаху повертай плечі й стегна разом, ніби закручуєш пружину, а потім розкручуй їх в удар — нехай ракетку веде поворот корпусу, а не тільки рука."
            )
        ),
        CorrectionType.FOLLOW_THROUGH to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Follow-Through",
                whatItChecks = "How open your elbow is at the end of the stroke, compared with the drill's reference: some drills fold the arm at the finish, others keep it open. With the phone in front of you it checks how high your hand finishes.",
                whyItMatters = "The finish shows what the arm did through the ball. A finish that changes from stroke to stroke makes the direction and spin of the ball harder to control.",
                howToFix = "Follow the cue: keep the elbow more open if it folds too much, or let the arm fold sooner if it stays too straight. Let the movement run on after contact instead of stopping at the ball."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Проведення (follow-through)",
                whatItChecks = "Наскільки розкритий лікоть у кінці удару порівняно з еталоном вправи: в одних вправах рука в кінці складається, в інших лишається відкритою. Коли телефон стоїть спереду, перевіряється, наскільки високо завершує рука.",
                whyItMatters = "Кінець удару показує, що рука робила крізь м'яч. Якщо щоразу завершувати по-різному, напрямок і обертання м'яча важче контролювати.",
                howToFix = "Роби так, як каже підказка: не згинай лікоть так сильно, якщо він складається забагато, або дай руці скластися раніше, якщо вона лишається надто прямою. Не зупиняй руку біля м'яча — дай руху продовжитись після контакту."
            )
        ),
        CorrectionType.CONTACT_HEIGHT to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Contact Height",
                whatItChecks = "How high or low the ball is relative to your body when your racket meets it, compared with your own baseline contact point.",
                whyItMatters = "Contact that's too high or too low forces awkward racket angles and timing — it's much harder to control depth and direction from an unusual contact height.",
                howToFix = "Aim to meet the ball at roughly waist height, slightly in front of your body, adjusting your footwork and timing rather than reaching up or down for it."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Висота контакту",
                whatItChecks = "Наскільки високо чи низько м'яч перебуває відносно тіла в момент удару ракеткою, порівняно з твоєю звичною точкою контакту.",
                whyItMatters = "Занадто високий або занадто низький контакт змушує тримати ракетку під незручним кутом і збиває тайминг — керувати глибиною й напрямком удару з нетипової висоти набагато важче.",
                howToFix = "Намагайся зустрічати м'яч приблизно на висоті пояса, трохи попереду тіла — підлаштовуй роботу ніг і тайминг, а не тягнись за м'ячем вгору чи вниз."
            )
        ),
        CorrectionType.ELBOW_POSITION to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Elbow Position",
                whatItChecks = "How far your elbow sits from your body during the stroke, compared with your own usual arm shape.",
                whyItMatters = "An elbow that drifts too far from the body loses connection to your core rotation, while one pressed too tightly against it restricts the swing — both make the stroke harder to repeat with the same power and shape.",
                howToFix = "Let the elbow stay a comfortable, consistent distance from your body — close enough to feel connected to the torso's rotation, loose enough that the arm can swing freely."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Позиція ліктя",
                whatItChecks = "Наскільки далеко лікоть перебуває від тіла під час удару, порівняно з твоєю звичною формою руки.",
                whyItMatters = "Лікоть, що надто відходить від тіла, втрачає зв'язок з обертанням корпусу, а притиснутий занадто щільно — обмежує розмах. Обидва варіанти ускладнюють повторення удару з однаковою силою й формою.",
                howToFix = "Тримай лікоть на зручній, стабільній відстані від тіла — достатньо близько, щоб відчувати зв'язок з обертанням корпусу, і достатньо вільно, щоб рука могла рухатись без затиснень."
            )
        ),
        CorrectionType.ELBOW_BEND to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Elbow work",
                whatItChecks = "How much your elbow closes between the wind-up and the finish, compared with your own usual. A low value means the arm stays open and the forearm isn't working.",
                whyItMatters = "The forearm is where much of the whip comes from. If the elbow barely closes through the stroke, the arm is moving as one stiff lever and you lose pace and touch.",
                howToFix = "Let the elbow fold as you swing through and let the forearm drive the racket — relaxed, not forced — so the elbow closes more from wind-up to finish."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Робота ліктя",
                whatItChecks = "Наскільки лікоть згинається між замахом і завершенням порівняно з твоїм звичним. Низьке значення означає, що рука лишається розкритою і передпліччя не працює.",
                whyItMatters = "Значна частина \"батога\" береться з передпліччя. Якщо лікоть майже не складається під час удару, рука рухається як один жорсткий важіль — ти втрачаєш швидкість і відчуття м'яча.",
                howToFix = "Дозволь ліктю складатися під час удару й нехай передпліччя веде ракетку — вільно, без напруги — тоді лікоть більше згинатиметься від замаху до завершення."
            )
        ),
        CorrectionType.ELBOW_WINDUP to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Elbow at wind-up",
                whatItChecks = "The angle of your elbow at the top of the backswing, compared with your own usual. A low value means the elbow is too folded before you swing. With the phone in front of you it checks how low your hand goes before the stroke.",
                whyItMatters = "An elbow that is already tight at wind-up leaves little room to accelerate: the stroke starts cramped and the forearm can't add speed. A hand that starts too high leaves no room to swing up through the ball.",
                howToFix = "Open the elbow a bit more as you take the racket back, so there's room to close it through the ball. If you were told to lower your hand, let the racket drop lower before you swing."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Лікоть на замаху",
                whatItChecks = "Кут ліктя у верхній точці замаху порівняно з твоїм звичним. Низьке значення означає, що лікоть надто складений ще до удару. Коли телефон стоїть спереду, перевіряється, наскільки низько опускається рука перед ударом.",
                whyItMatters = "Лікоть, який уже стиснутий на замаху, залишає мало місця для прискорення: удар починається скуто, а передпліччя не додає швидкості. Якщо рука стартує зависоко, немає місця для руху вгору крізь м'яч.",
                howToFix = "Трохи більше розкривай лікоть, відводячи ракетку назад, щоб було куди його згинати крізь м'яч. Якщо тобі сказали опустити руку, опусти ракетку нижче, перш ніж бити."
            )
        ),
        CorrectionType.STROKE_SPEED to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Stroke Speed",
                whatItChecks = "How fast your racket moves through the stroke, compared with your own typical swing speed for this drill.",
                whyItMatters = "A swing that's noticeably faster or slower than your usual pace tends to break down timing and contact quality — speed and control need to scale together for the stroke to stay repeatable.",
                howToFix = "Match the pace you use on your best reps: don't rush the swing for extra power, and don't decelerate defensively — a smooth, committed swing at your own tempo is easier to control."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Швидкість удару",
                whatItChecks = "Наскільки швидко рухається ракетка протягом удару, порівняно з твоєю звичною швидкістю в цій вправі.",
                whyItMatters = "Удар, помітно швидший або повільніший за твій звичний темп, зазвичай збиває тайминг і якість контакту — швидкість і контроль мають зростати разом, щоб удар лишався стабільним.",
                howToFix = "Тримай темп, як у твоїх найкращих повторах: не прискорюй удар заради додаткової сили і не гальмуй його з обережності — плавний, впевнений рух у власному темпі легше контролювати."
            )
        ),
        CorrectionType.KNEE_BEND to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Knee Bend",
                whatItChecks = "How bent your knees are (the hip-knee-ankle angle) during the backswing and the strike, i.e. whether you stay in a loaded, slightly crouched stance instead of standing up straight.",
                whyItMatters = "Bent knees are where balance and leg drive come from — standing tall kills power transfer and makes it much harder to recover quickly between shots.",
                howToFix = "Stay low in an athletic ready stance with knees softly bent and weight on the balls of your feet, and keep that bend through the stroke instead of straightening up into contact."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Згин колін",
                whatItChecks = "Наскільки зігнуті твої коліна (кут стегно-коліно-гомілка) під час замаху й удару, тобто чи тримаєшся ти в завантаженій, трохи присадкуватій стійці, замість того щоб стояти прямо.",
                whyItMatters = "Саме зігнуті коліна дають баланс і силу ніг — рівна стійка вбиває передачу сили в удар і сильно ускладнює швидке відновлення між ударами.",
                howToFix = "Тримайся низько в атлетичній готовій стійці з м'яко зігнутими колінами й вагою на передній частині стоп, і зберігай цей згин протягом усього удару, замість того щоб випрямлятись у момент контакту."
            )
        ),
        CorrectionType.POSTURE to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Posture",
                whatItChecks = "How far your upper body leans forward or stays upright (your spine's angle) at the strike, compared with your own usual posture.",
                whyItMatters = "Your torso lean sets your balance and the height you strike from — standing too upright or tipping too far forward moves your contact point and makes timing and recovery harder.",
                howToFix = "Hinge slightly forward from the hips into an athletic, balanced posture and keep that same lean through the stroke, rather than standing tall or bending over the ball."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Постава",
                whatItChecks = "Наскільки твій корпус нахилений уперед чи тримається прямо (кут хребта) у момент удару, порівняно з твоєю звичною поставою.",
                whyItMatters = "Нахил корпусу задає баланс і висоту, з якої ти б'єш — надто пряма стійка або надто сильний нахил зміщують точку контакту й ускладнюють тайминг і відновлення.",
                howToFix = "Трохи нахились уперед від стегон в атлетичну, збалансовану поставу й тримай той самий нахил протягом удару, замість того щоб стояти прямо чи нависати над м'ячем."
            )
        ),
        CorrectionType.GENERAL to mapOf(
            FeedbackLang.EN to FeedbackExplanation(
                title = "Technique",
                whatItChecks = "Your overall stroke mechanics for this rep, compared against your personal baseline across the tracked joints and timing.",
                whyItMatters = "Small technical drifts compound — a stroke that's a little off in several places at once is much less repeatable than one small, isolated deviation.",
                howToFix = "Focus on one cue at a time rather than trying to fix everything at once, and compare each rep against how your best reps feel, not an abstract ideal."
            ),
            FeedbackLang.UA to FeedbackExplanation(
                title = "Техніка",
                whatItChecks = "Загальну механіку твого удару в цьому повторі, порівняно з твоїм особистим еталоном за відстежуваними суглобами й таймінгом.",
                whyItMatters = "Невеликі технічні відхилення накопичуються — удар, який трохи \"пливе\" одразу в кількох місцях, набагато менш стабільний, ніж одне ізольоване відхилення.",
                howToFix = "Зосереджуйся на одній підказці за раз замість того, щоб виправляти все одразу, і порівнюй кожен повтор із відчуттям своїх найкращих спроб, а не з абстрактним ідеалом."
            )
        )
    )
}

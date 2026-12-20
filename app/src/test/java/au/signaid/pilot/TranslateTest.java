package au.signaid.pilot;

import android.Manifest;
import android.content.*;
import android.content.pm.*;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.*;
import android.widget.Button;
import org.junit.*;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercise Sign Aid against a simulated editor. The real Translate app needs a phone check. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class TranslateTest {
    private static final String TRANSLATE = "com.google.android.apps.translate";
    private final Context app = RuntimeEnvironment.getApplication();

    @Test public void keyboardIsRegisteredWithAndroid() throws Exception {
        PackageManager pm = app.getPackageManager();
        ComponentName component = new ComponentName(app, SignKeyboard.class);
        ServiceInfo ime = pm.getServiceInfo(component, PackageManager.GET_META_DATA);
        assertTrue(ime.exported);
        assertEquals(Manifest.permission.BIND_INPUT_METHOD, ime.permission);
        assertTrue(ime.metaData.getInt("android.view.im") != 0);
        assertTrue(pm.queryIntentServices(new Intent("android.view.InputMethod")
                .setPackage(app.getPackageName()),0).stream()
                .anyMatch(service -> service.serviceInfo.name.equals(component.getClassName())));
        assertFalse(pm.getActivityInfo(new ComponentName(app,Capture.class),0).exported);
    }

    // The receiver is outside this APK. Exercise real IME callbacks with a controlled editor.
    private static final String START = "Use camera for Auslan";
    private static final String INSERT = "Insert into Google Translate";
    private SignKeyboard keyboard;
    private InputMethod ime;
    private View panel;
    private EditorInfo source;
    private Editor editor;
    private ActivityController<Capture> activity;

    private static final class Editor extends BaseInputConnection {
        ExtractedText content = new ExtractedText();
        int writes;
        String written;
        int cursor;
        boolean connected = true;

        Editor(View target) {
            super(target, true);
            content.text = "";
        }

        @Override public ExtractedText getExtractedText(ExtractedTextRequest request,int flags) {
            return content;
        }

        @Override public boolean commitText(CharSequence value,int position) {
            writes++;
            written = value.toString();
            cursor = position;
            return connected;
        }
    }

    private void startKeyboard() {
        keyboard = Robolectric.setupService(SignKeyboard.class);
        ime = keyboard.onCreateInputMethodInterface();
        panel = keyboard.onCreateInputView();
        source = new EditorInfo();
        source.packageName = TRANSLATE;
        source.fieldId = 17;
        source.inputType = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        source.hintText = "Enter text";
        editor = new Editor(panel);
        focus();
    }

    private void focus() {
        ime.startInput(editor, source);
        keyboard.onStartInputView(source, false);
    }

    @After public void cleanUp() {
        if(activity != null) activity.close();
        if(keyboard != null) keyboard.onDestroy();
        Pass.shared.reset();
    }

    private static Button find(View root, String label) {
        if(root instanceof Button button && label.contentEquals(button.getText())) return button;
        if(root instanceof ViewGroup group) {
            for(int i=0; i<group.getChildCount(); i++) {
                Button found = find(group.getChildAt(i), label);
                if(found != null) return found;
            }
        }
        return null;
    }

    private static Button click(View root, String label) {
        Button button = find(root,label);
        assertNotNull("Expected button: "+label,button);
        assertTrue(button.performClick());
        return button;
    }

    private Intent nextLaunch() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private View openReview(Intent intent) throws Exception {
        Library.catalogue(app); // Prime the real APK asset before the background lookup.
        activity = Robolectric.buildActivity(Capture.class, intent).setup();
        View screen = activity.get().getWindow().getDecorView();
        awaitReady(screen);
        return screen;
    }

    private void awaitReady(View screen) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while(find(screen,"Type instead")==null && System.nanoTime()<deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(5);
        }
        assertNotNull(find(screen,"Type instead"));
    }

    private View draft(Intent intent) throws Exception {
        View screen=openReview(intent);
        for(String key : new String[]{"Type instead","T","e","n","Review wording"}) click(screen,key);
        assertNull("Nothing leaves the review screen before approval",nextLaunch());
        return screen;
    }

    private Intent startFromKeyboard() {
        startKeyboard();
        click(panel,START);
        Intent capture = nextLaunch();
        assertEquals(new ComponentName(app,Capture.class), capture.getComponent());
        assertTrue(capture.getLongExtra("session",0)>0);
        keyboard.onFinishInputView(true);
        EditorInfo camera = new EditorInfo();
        camera.packageName = app.getPackageName();
        ime.startInput(new Editor(panel),camera);
        return capture;
    }
    private void approveFromKeyboard() throws Exception {
        View screen = draft(startFromKeyboard());
        click(screen,"Approve and return to keyboard");
        assertTrue(activity.get().isFinishing());
        activity.close();
        activity = null;
        assertNull(nextLaunch());
        assertEquals(0,editor.writes);
    }

    private void awaitButton(View root,String label)throws Exception{
        long end=System.nanoTime()+3_000_000_000L;
        while(find(root,label)==null && System.nanoTime()<end){
            shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(5);
        }
        assertNotNull(label,find(root,label));
    }

    @Test public void liveKeyboardFinalizesThenInsertsOnce()throws Exception{
        startKeyboard();
        click(panel,"Sign-to-text");
        Intent launch=nextLaunch();
        assertEquals(new ComponentName(app,Live.class),launch.getComponent());
        assertFalse(app.getPackageManager().getActivityInfo(launch.getComponent(),0).exported);
        keyboard.onFinishInputView(true);
        try(ActivityController<Live> flow=Robolectric.buildActivity(Live.class,launch).setup()){
            Live screen=flow.get();
            View root=screen.getWindow().getDecorView();
            assertNotNull(find(root,"Next"));
            // Render the real camera controls without opening hardware.
            screen.renderCamera();
            click(root,"Minimize");click(root,"Expand");
            screen.display(new LiveTurns.Update("Signing","unfinished",false));
            assertEquals(0,editor.writes);
            assertNull(nextLaunch());
            screen.display(new LiveTurns.Update("Added","me",true));
            screen.display(new LiveTurns.Update("Added","busy",true));
            click(root,"Re-sign");
            screen.display(new LiveTurns.Update("Added","tired",true));
            click(root,"I am tired.");
            click(root,"✓ Done");
            awaitButton(root,"Approve and return to keyboard");
            assertEquals(0,editor.writes);
            click(root,"Approve and return to keyboard");
            assertTrue(screen.isFinishing());
            assertNull(nextLaunch());
        }
        focus();
        assertEquals(0,editor.writes);
        Button insert=click(panel,INSERT);
        insert.performClick();
        assertEquals(1,editor.writes);
        assertEquals("I am tired.",editor.written);
    }

    @Test public void liveStandaloneSupportsEditingBeforePlainTextShare()throws Exception{
        try(ActivityController<Live> flow=Robolectric.buildActivity(Live.class).setup()){
            Live screen=flow.get();
            View root=screen.getWindow().getDecorView();
            screen.renderCamera();
            screen.display(new LiveTurns.Update("Added","Tea",true));
            click(root,"Sign-to-text");
            awaitButton(root,"Right");
            for(String key:new String[]{"Left","Delete","e","Right","?","✓ Done"})click(root,key);
            assertNull(nextLaunch());
            click(root,"Share English with Google Translate");
            Intent i=nextLaunch();
            assertEquals(TRANSLATE,i.getPackage());
            assertEquals(Intent.ACTION_SEND,i.getAction());
            assertEquals("text/plain",i.getType());
            assertEquals("Tea?",i.getStringExtra(Intent.EXTRA_TEXT));
            assertNull(i.getData());
            assertFalse(i.hasExtra(Intent.EXTRA_STREAM));
        }
    }

    @Test public void liveAfterDeclineOrInterruptionCannotSendAnUnfinishedTurn()throws Exception{
        startKeyboard();click(panel,"Sign-to-text");
        Intent launch=nextLaunch();keyboard.onFinishInputView(true);
        try(ActivityController<Live> flow=Robolectric.buildActivity(Live.class,launch).setup()){
            Live screen=flow.get();
            View root=screen.getWindow().getDecorView();
            screen.renderCamera();
            screen.display(new LiveTurns.Update("Signing","guess",false));
            screen.display(new LiveTurns.Update("Missed","",true));
            assertNull(find(root,"Approve and return to keyboard"));
            assertNotNull(find(root,"Re-sign"));
            assertNull(find(root,"Skip this turn and review"));
            flow.pause();
            assertTrue(screen.isFinishing());
        }
        focus();assertNull(find(panel,INSERT));assertEquals(0,editor.writes);
    }

    @Test public void liveKeyboardWordCompletionIsOptionalAndLocal(){
        android.widget.LinearLayout row=Ui.stack(app);
        String[] result={null};
        TouchEditor editor=new TouchEditor(row,"I need te",200,t->result[0]=t,t->fail());
        editor.vocabulary(new String[]{"Tea","Team","Tennis","Test"});
        assertNull(result[0]);
        click(row,"tea");
        assertNull(result[0]);
        click(row,"✓ Done");
        assertEquals("I need tea",result[0]);
        assertNull(nextLaunch());
    }

    @Test public void liveModelsLoadOnlyWithExpectedRoutes()throws Exception{
        assertArrayEquals(new String[]{"","sign","spell"},Library.live(app).labels);
        assertNotNull(Library.reader(app));
    }

    @Test public void standaloneSharesOnlyApprovedPlainTextToTranslate() throws Exception {
        View screen = draft(new Intent(app,Capture.class));
        click(screen,"Share English with Google Translate");
        Intent share = nextLaunch();
        assertNotNull(share);
        assertEquals(TRANSLATE,share.getPackage());
        assertEquals(Intent.ACTION_SEND,share.getAction());
        assertEquals("text/plain",share.getType());
        assertEquals("Ten",share.getStringExtra(Intent.EXTRA_TEXT));
        assertNull(share.getData());
        assertFalse(share.hasExtra(Intent.EXTRA_STREAM));
        assertNull(nextLaunch());
    }

    @Test public void insertsOnceIntoRecreatedConnectionOnlyAfterExplicitTap() throws Exception {
        approveFromKeyboard();
        Editor original = editor;
        editor = new Editor(panel);
        focus();
        assertEquals(0,editor.writes);
        Button insert = click(panel,INSERT);
        insert.performClick(); // A second event from the old view cannot repeat the write.
        assertEquals(0,original.writes);
        assertEquals(1,editor.writes);
        assertEquals("Ten",editor.written);
        assertEquals(1,editor.cursor);
        assertNull(find(panel,INSERT));
    }

    @Test public void rejectsWrongAppSearchPasswordAndUnreadableOrOccupiedFields() {
        startKeyboard();
        assertNotNull(find(panel,START));
        source.packageName = TRANSLATE + ".other";
        focus();
        assertNull(find(panel,START));
        source.packageName = TRANSLATE;
        source.imeOptions = EditorInfo.IME_ACTION_SEARCH;
        focus();
        assertNull(find(panel,START));
        source.imeOptions = 0;
        source.hintText = "Search languages";
        focus();
        assertNull(find(panel,START));
        source.hintText = null;
        source.inputType = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        focus();
        assertNull(find(panel,START));
        source.inputType = android.text.InputType.TYPE_CLASS_TEXT;
        editor.content.text = "Existing text";
        focus();
        assertNull(find(panel,START));
        editor.content = null;
        focus();
        assertNull(find(panel,START));
        assertEquals(0,editor.writes);
        assertNull(nextLaunch());
    }

    @Test public void differentFieldOnReturnInvalidatesApproval() throws Exception {
        approveFromKeyboard();
        source.fieldId++;
        focus();
        assertNull(find(panel,INSERT));
        source.fieldId--;
        focus();
        assertNull(find(panel,INSERT));
        assertEquals(0,editor.writes);
    }

    @Test public void changeAfterReturnPreventsOverwrite() throws Exception {
        approveFromKeyboard();
        focus();
        editor.content.text = "New input";
        click(panel,INSERT);
        assertEquals(0,editor.writes);
        assertNull(find(panel,INSERT));
    }

    @Test public void failedCommitCannotBeRetriedByTheKeyboard() throws Exception {
        approveFromKeyboard();
        focus();
        editor.connected = false;
        Button insert = click(panel,INSERT);
        assertEquals(1,editor.writes);
        editor.connected = true;
        insert.performClick();
        focus();
        assertEquals(1,editor.writes);
        assertNull(find(panel,INSERT));
    }

    @Test public void discardAfterApprovalLeavesTranslateUntouched() throws Exception {
        approveFromKeyboard();
        focus();
        click(panel,"Discard draft");
        focus();
        assertNull(find(panel,INSERT));
        assertEquals(0,editor.writes);
        assertNull(nextLaunch());
    }

    @Test public void missingShareReceiverKeepsDraftLocal() throws Exception {
        View screen = draft(new Intent(app,Capture.class));
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        click(screen,"Share English with Google Translate");
        assertFalse(activity.get().isFinishing());
        assertNotNull(find(screen,"Edit wording"));
        assertNull(nextLaunch());
    }

    @Test public void leavingTranslateInvalidatesThePendingDraft() throws Exception {
        approveFromKeyboard();
        source.packageName = "example.notes";
        focus();
        assertNull(find(panel,INSERT));
        source.packageName = TRANSLATE;
        focus();
        assertNull(find(panel,INSERT));
        assertEquals(0,editor.writes);
    }

    @Test public void delayedTapCannotInsertExpiredText() throws Exception {
        approveFromKeyboard();
        focus();
        Button stale = find(panel,INSERT);
        assertNotNull(stale);
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61));
        assertNull(find(panel,INSERT));
        stale.performClick();
        assertEquals(0,editor.writes);
    }

    // Inject recognised tokens after camera capture. All subsequent UI and IME calls are real.
    @Test public void pacedEnglishNeedsBothApprovalsAndPreservesNegation() throws Exception {
        View screen=openReview(startFromKeyboard());
        click(screen,"Paced sentence");
        activity.get().reviewParts(java.util.Arrays.asList("Me","Not","Like","Tea"));
        assertNull(find(screen,"Approve and return to keyboard"));
        click(screen,"Review suggested English");
        assertEquals(0,editor.writes);
        assertNull(nextLaunch());
        click(screen,"Approve and return to keyboard");
        activity.close();
        activity=null;
        focus();
        assertEquals(0,editor.writes);
        click(panel,INSERT);
        assertEquals("I do not like tea.",editor.written);
        assertEquals(1,editor.writes);
    }

    @Test public void missedLettersCannotSlipIntoSharedWord() throws Exception {
        View screen=openReview(new Intent(app,Capture.class));
        click(screen,"Letter by letter");
        activity.get().reviewParts(java.util.Arrays.asList("B","[…]","O","K"));
        assertNull(find(screen,"Review spelling"));
        assertNull(find(screen,"Share English with Google Translate"));
        click(screen,"2    Missed sign · Type wording");
        click(screen,"O");
        click(screen,"Review wording");
        click(screen,"Review spelling");
        assertNull(nextLaunch());
        click(screen,"Share English with Google Translate");
        Intent sent=nextLaunch();
        assertEquals("BOOK",sent.getStringExtra(Intent.EXTRA_TEXT));
        assertEquals(TRANSLATE,sent.getPackage());
        assertNull(nextLaunch());
    }

    @Test public void uncertainPhraseRequiresSelectionBeforeReview() throws Exception {
        View screen=openReview(new Intent(app,Capture.class));
        click(screen,"Connected phrase");
        awaitReady(screen);
        assertNotNull(find(screen,"See phrase list"));
        Connected model=Library.connected(app,false);
        activity.get().reviewConnected(new Connected.Result("i know",Math.nextDown(model.cutoff),model.cutoff));
        assertNull(find(screen,"Share English with Google Translate"));
        assertNull(find(screen,"Thank you."));
        click(screen,"Choose manually from the full list");
        click(screen,"Thank you.");
        assertNull(nextLaunch());
        click(screen,"Share English with Google Translate");
        Intent sent=nextLaunch();
        assertEquals(TRANSLATE,sent.getPackage());
        assertEquals("Thank you.",sent.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test public void acceptedPhraseStaysLocalUntilExplicitShare() throws Exception {
        View screen=openReview(new Intent(app,Capture.class));
        click(screen,"Connected phrase");
        awaitReady(screen);
        Connected model=Library.connected(app,false);
        assertTrue(java.util.Arrays.asList(model.labels).contains("see you next time"));
        activity.get().reviewConnected(new Connected.Result("see you next time",model.cutoff,model.cutoff));
        assertNull(nextLaunch());
        click(screen,"Share English with Google Translate");
        Intent sent=nextLaunch();
        assertEquals(Intent.ACTION_SEND,sent.getAction());
        assertEquals("text/plain",sent.getType());
        assertEquals(TRANSLATE,sent.getPackage());
        assertEquals("See you next time.",sent.getStringExtra(Intent.EXTRA_TEXT));
        assertNull(nextLaunch());
    }

    @Test public void declinedSpellingNeverReachesKeyboard() throws Exception {
        View screen=openReview(startFromKeyboard());
        click(screen,"Continuous fingerspelling");
        awaitReady(screen);
        Connected model=Library.connected(app,true);
        activity.get().reviewConnected(new Connected.Result("EGG",Math.nextDown(model.cutoff),model.cutoff));
        assertNotNull(find(screen,"Choose manually from the full list"));
        assertNull(find(screen,"Approve and return to keyboard"));
        assertNull(nextLaunch());
        activity.close();
        activity=null;
        focus();
        assertEquals(0,editor.writes);
        assertNull(find(panel,INSERT));
    }

    @Test public void checkingPossiblePhraseCannotSendAndBackRemovesIt() throws Exception {
        View screen=openReview(new Intent(app,Capture.class));
        click(screen,"Connected phrase");
        awaitReady(screen);
        activity.get().reviewConnected(Connected.compare(
            new Connected.Result("well our time is up",.91f,.93f),
            new Connected.Result("well our time is up",.94f,.99f),.90f));
        assertNull(find(screen,"Share English with Google Translate"));
        click(screen,"Check a possible match");
        assertNull(find(screen,"Share English with Google Translate"));
        click(screen,"Back without adding");
        assertNull(find(screen,"Use this wording for review"));
        assertNull(find(screen,"Share English with Google Translate"));
        assertNull(nextLaunch());
        click(screen,"Check a possible match");
        click(screen,"Use this wording for review");
        assertNull(nextLaunch());
        click(screen,"Share English with Google Translate");
        Intent sent=nextLaunch();
        assertEquals(TRANSLATE,sent.getPackage());
        assertEquals("Well our time is up.",sent.getStringExtra(Intent.EXTRA_TEXT));
        assertNull(nextLaunch());
    }

    @Test public void optionalSpellingNeedsSeparateApprovalAndInsertion() throws Exception {
        View screen=openReview(startFromKeyboard());
        click(screen,"Continuous fingerspelling");
        awaitReady(screen);
        activity.get().reviewConnected(Connected.compare(
            new Connected.Result("MILK",.78f,.9303f),
            new Connected.Result("MILK",.91f,.85f),.8033f));
        click(screen,"Check a possible match");
        assertNull(find(screen,"Approve and return to keyboard"));
        assertEquals(0,editor.writes);
        click(screen,"Use this wording for review");
        assertEquals(0,editor.writes);
        click(screen,"Approve and return to keyboard");
        activity.close();
        activity=null;
        focus();
        assertEquals(0,editor.writes);
        click(panel,INSERT);
        assertEquals("MILK",editor.written);
        assertEquals(1,editor.writes);
        assertNull(nextLaunch());
    }

    @Test public void acceptedSpellingStillNeedsReviewAndInsert() throws Exception {
        View screen=openReview(startFromKeyboard());
        click(screen,"Continuous fingerspelling");
        awaitReady(screen);
        assertNotNull(find(screen,"See spelling list"));
        Connected model=Library.connected(app,true);
        activity.get().reviewConnected(new Connected.Result("EGG",model.cutoff,model.cutoff));
        assertNull(nextLaunch());
        assertEquals(0,editor.writes);
        click(screen,"Approve and return to keyboard");
        activity.close();
        activity=null;
        focus();
        assertEquals(0,editor.writes);
        click(panel,INSERT);
        assertEquals("EGG",editor.written);
        assertEquals(1,editor.writes);
    }
}

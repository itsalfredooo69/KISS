package fr.neamar.kiss.dataprovider.simpleprovider;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import fr.neamar.kiss.DataHandler;
import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.dataprovider.ContactsProvider;
import fr.neamar.kiss.normalizer.PhoneNormalizer;
import fr.neamar.kiss.normalizer.StringNormalizer;
import fr.neamar.kiss.pojo.PhonePojo;
import fr.neamar.kiss.pojo.Pojo;
import fr.neamar.kiss.searcher.Searcher;
import fr.neamar.kiss.utils.PhoneUtils;

public class PhoneProvider extends SimpleProvider<PhonePojo> {
    private static final String PHONE_SCHEME = "phone://";

    private final Context context;

    public PhoneProvider(Context context) {
        this.context = context;
    }

    @Override
    public void requestResults(String query, Searcher searcher) {
        // Phone numbers are resolved by ID for history and favorites only.
        // In particular, typing digits must not create a call result.
    }

    @Override
    public boolean mayFindById(String id) {
        return id.startsWith(PHONE_SCHEME);
    }

    @Override
    @Nullable
    public Pojo findById(String id) {
        String phoneNumber = id.replaceFirst(Pattern.quote(PHONE_SCHEME), "");
        if (!PhoneUtils.isPhoneNumber(phoneNumber)) {
            return null;
        }
        return getResult(phoneNumber, false);
    }

    @NonNull
    public List<Pojo> findByPhone(String phoneNumber) {
        if (!PhoneUtils.isPhoneNumber(phoneNumber)) {
            return Collections.emptyList();
        }
        // search for existing contacts first
        DataHandler dataHandler = KissApplication.getApplication(context).getDataHandler();
        ContactsProvider contactsProvider = dataHandler.getContactsProvider();
        if (contactsProvider != null) {
            List<Pojo> pojos = contactsProvider.findByPhone(phoneNumber);
            if (!pojos.isEmpty()) {
                return pojos;
            }
        }
        // return generic phone pojo
        return Collections.singletonList(getResult(phoneNumber, false));
    }

    /**
     * @param phoneNumber phone number to use in the result
     * @param fromSearch whether to use the constant search identifier instead of the history identifier.
     * @return a result that may have a fake id.
     */
    private PhonePojo getResult(String phoneNumber, boolean fromSearch) {
        PhoneUtils phoneUtils = new PhoneUtils(context);
        String formattedPhone = phoneUtils.format(phoneNumber);
        StringNormalizer.Result normalizedPhone = PhoneNormalizer.normalizeWithResult(phoneNumber);

        String historyId = PHONE_SCHEME + normalizedPhone.toString();
        String searchId = PHONE_SCHEME + "search";
        String id = fromSearch ? searchId : historyId;
        PhonePojo pojo = new PhonePojo(id, historyId, formattedPhone, searchId);

        String phoneNumberAfterFirstCharacter = formattedPhone.substring(1);
        pojo.relevance = !phoneNumberAfterFirstCharacter.contains("*") && !phoneNumberAfterFirstCharacter.contains("+") ? 20 : 15;
        pojo.setName(formattedPhone, false);
        return pojo;
    }
}

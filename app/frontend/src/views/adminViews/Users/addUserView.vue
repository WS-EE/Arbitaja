<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { MIN_PASSWORD_LENGTH } from '@/utils/password'
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { apiClient, SignupRequest, ensureOk } from '@/services/api';

const router = useRouter();

const form = ref<SignupRequest>({
    username: '',
    password: '',
    full_name: '',
    email: '',
    school_id: undefined,
});

const submit = async () => {
    try {
        const response = await apiClient.users.adminCreate(form.value);
        ensureOk(response)
        showAlert('User "' + form.value.username + '" created successfully.', 'success');
        setTimeout(() => router.push('/admin/users/user'), 1000);
    } catch (e) {
        showAlert('Could not create user.\n' + errorMessage(e), 'danger', 9000);
    }
};
</script>

<template>
    <div class="container mt-3">
        <h3>Create User</h3>
        <form @submit.prevent="submit" class="mt-3">
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Username</label>
                <div class="col-sm-9">
                    <input v-model="form.username" type="text" class="form-control" required placeholder="username" />
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Password</label>
                <div class="col-sm-9">
                    <input v-model="form.password" type="password" class="form-control" required
                           :minlength="MIN_PASSWORD_LENGTH" aria-describedby="passwordHelp" />
                    <div class="form-text" id="passwordHelp">Use at least {{ MIN_PASSWORD_LENGTH }} characters.</div>
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Full Name</label>
                <div class="col-sm-9">
                    <input v-model="form.full_name" type="text" class="form-control" required placeholder="Full Name" />
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Email</label>
                <div class="col-sm-9">
                    <input v-model="form.email" type="email" class="form-control" required placeholder="user@example.com" />
                </div>
            </div>
            <div class="d-flex justify-content-end gap-2 mb-4">
                <button type="button" class="btn btn-outline-dark" @click="router.back()">Cancel</button>
                <button type="submit" class="btn btn-success">Create User</button>
            </div>
        </form>
    </div>
</template>

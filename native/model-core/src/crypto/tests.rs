// Regression vectors captured from Java CityHash, MT19937 and YsmCrypt.
use super::*;
use sha2::{Digest, Sha256};
fn data(length: usize) -> Vec<u8> {
    (0..length).map(|i| (i * 37 + 11) as u8).collect()
}
fn hex(s: &str) -> Vec<u8> {
    (0..s.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&s[i..i + 2], 16).unwrap())
        .collect()
}
fn digest(bytes: &[u8], expected: &str) {
    assert_eq!(Sha256::digest(bytes).as_slice(), hex(expected));
}
#[test]
fn cityhash_matches_java_at_length_boundaries() {
    let mut lengths: Vec<usize> = (0..=257).collect();
    lengths.extend([
        511, 512, 513, 4095, 4096, 4097, 8127, 8128, 8129, 16383, 16384, 16385, 1048576,
    ]);
    for (seed, expected) in [
        (
            0u64,
            "04b725b35a6617e200d445f0e1d320fb905373a7aeda1167a33daad35f2d1537",
        ),
        (
            1u64,
            "f737de0b901f7066bf5a4e19dbcf2c0378dbd2e0292d8b9cccb65b47f2ec2366",
        ),
        (
            18446744073709551615u64,
            "32abdae5cfed7a73ab558a1ba676ed0128da8da7cc1e674481374541c158e6a6",
        ),
        (
            9223372036854775808u64,
            "fdc4b61304c811d66b348179099e3148b65d42cf560f0a8bc43079e83b9a8dde",
        ),
        (
            14994677486147417473u64,
            "d354219b89d757fb9618c44fc6b6e3ea5e0936160beabb7232a84ad8ec82c336",
        ),
        (
            11409194399050398761u64,
            "63b3daa1058fd5e1f4356f1615544cf8e4fd6b42c0c11010f6e7cccce2e334a5",
        ),
    ] {
        let mut bytes = Vec::new();
        for n in &lengths {
            bytes.extend_from_slice(&seeded(&data(*n), seed).to_le_bytes());
        }
        digest(&bytes, expected);
    }
}
#[test]
fn mt19937_matches_java_across_state_twists() {
    for (seed, expected) in [
        (
            0u64,
            "2b9a0f4108ec25e5162d779dcce7cff3598919119eb2a7d76b05a10349425d54",
        ),
        (
            1u64,
            "ac80955924e70e17d59869d58779bfcc5fd241d7e9a575cbe900c64cb0c5d45a",
        ),
        (
            18446744073709551615u64,
            "314d78701ba81c3f24bd05c0948296299b2abfbda6ecc6f9de2d6a65256196d2",
        ),
        (
            9223372036854775808u64,
            "06a2329e42631afd6578110e7e85e11d674cb1d1f7ee0442027468266051773e",
        ),
        (
            14994677486147417473u64,
            "c29c4b736d3bce75a7dae0a28437f32dae35ffd7520ccfeff0de87290619cc86",
        ),
        (
            11409194399050398761u64,
            "7b9b8127ee28bd2b1ca038fcd0bbaa5341553c360604146e68b42dc467c59362",
        ),
    ] {
        let mut mt = Mt::new(seed);
        let mut bytes = Vec::new();
        for _ in 0..2049 {
            bytes.extend_from_slice(&mt.next().to_le_bytes());
        }
        digest(&bytes, expected);
    }
}
#[test]
fn modified_xchacha_matches_java_across_blocks_and_state_updates() {
    for (seed, expected) in [
        (
            0usize,
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        ),
        (
            1usize,
            "2f0fd1e89b8de1d57292742ec380ea47066e307ad645f5bc3adad8a06ff58608",
        ),
        (
            7usize,
            "6a3c82a2171b62ae17e3b1d483a0d78d713b9e0af69e33c3bb8f2847187968b5",
        ),
        (
            8usize,
            "2c25dd1ae385064ea32e8010a92a407cdd245ad99805a9ff5893f3790d420b87",
        ),
        (
            9usize,
            "34bbcf80c16bc6bdac12aa84f5e6d1e2729ee16f6a0631789d1f9d2fce58262a",
        ),
        (
            63usize,
            "aefecb5ad3918c8429112869d2856f53108f5187172b9fa0be008165da647e51",
        ),
        (
            64usize,
            "856125acc2aaf10b0864750714debabb6101249cf2966a82bf8fba4fea69cf95",
        ),
        (
            65usize,
            "3ff5c30fe216ace3c3134b15a2db1c6b7bd6d532c966f95a9cfd48fd6b518d0e",
        ),
        (
            4095usize,
            "c77404a9874ae12d20b3107a0c172b09f08e47d049108df3b05e16cb76174dc5",
        ),
        (
            4096usize,
            "22de400557c5c4b1ea5f8a2a2dcd457922eafbe17743a4abc7efcefe5c55c6ec",
        ),
        (
            4097usize,
            "70f2039b867f4f3071e4412a1fac8becd36d51ad6362277ed17377b6fa669ee4",
        ),
        (
            8127usize,
            "33567fe274f53d09cf99dc2ddb5f1449da56c69e9979d649cdcf5748a3a000fc",
        ),
        (
            8128usize,
            "53c59c4d33e616df137c0df0bb6b31c76c395b6b46eb9c12b8d2bd3dc2ef6769",
        ),
        (
            8129usize,
            "4cc8b8c2c7442f1396eff6b7e2b71e2d808f8b431b18933647af5a0ee1100aa1",
        ),
        (
            16384usize,
            "f96956dceb3cfb8d004b08461e81a50763c4652df1c88b3812a742ef7e08f73f",
        ),
        (
            65536usize,
            "63e8095562495731ab7c8dd99418fea496f8bf8ba74aeb9a5e96c24ca5715465",
        ),
    ] {
        digest(
            &chacha(&data(seed), &data(32), &data(24), 0xa62b1a2c43842bc3),
            expected,
        );
    }
}
#[test]
fn java_envelope_decrypts_and_rejects_damage() {
    let file = hex(
        "efbbbf595347500003000000c8bbe19044a0e46431c732d645d506dd50d6062bb32c1f51bde03dc470b05e342d6e0b9a8420fd2698aeee1d65dab32090dc25e963fb3946fe79094c68dd66204e66b89fb2b5e71d6586ae83b3b6124fa8fb68caf8dad8813a6e265353ca41e859152a250a60b5531dd08fb1d8f5ca2f",
    );
    assert_eq!(
        decrypt(&file).unwrap().as_slice(),
        hex("28b52ffd2403e0ead4010203")
    );
    for n in 0..72 {
        assert!(decrypt(&file[..n]).is_err());
    }
    let mut damaged = file.clone();
    let at = damaged.len() / 2;
    damaged[at] ^= 1;
    assert!(decrypt(&damaged).is_err());
    assert!(decrypt(&file[..file.len() - 1]).is_err());
    let mut header = file;
    header.fill(1);
    assert!(decrypt(&header).is_err());
}

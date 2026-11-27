use crate::Result;

pub struct Reader<'a> {
    pub bytes: &'a [u8],
    pub at: usize,
}
impl<'a> Reader<'a> {
    pub fn new(bytes: &'a [u8]) -> Self {
        Self { bytes, at: 0 }
    }
    pub fn take(&mut self, n: usize) -> Result<&'a [u8]> {
        if n > self.bytes.len() - self.at {
            return Err("Truncated model data".into());
        }
        let start = self.at;
        self.at += n;
        Ok(&self.bytes[start..self.at])
    }
    pub fn byte(&mut self) -> Result<u8> {
        Ok(self.take(1)?[0])
    }
    pub fn int(&mut self) -> Result<i32> {
        Ok(i32::from_le_bytes(self.take(4)?.try_into().unwrap()))
    }
    pub fn float(&mut self) -> Result<f32> {
        Ok(f32::from_bits(self.int()? as u32))
    }
    pub fn var(&mut self) -> Result<i32> {
        let mut value = 0u32;
        for shift in (0..64).step_by(7) {
            let b = self.byte()?;
            value |= ((b & 127) as u32).wrapping_shl(shift);
            if b & 128 == 0 {
                return Ok(value as i32);
            }
        }
        Err("VarInt too big".into())
    }
    pub fn var_long(&mut self) -> Result<i64> {
        let mut value = 0u64;
        for shift in (0..64).step_by(7) {
            let b = self.byte()?;
            value |= ((b & 127) as u64).wrapping_shl(shift);
            if b & 128 == 0 {
                return Ok(value as i64);
            }
        }
        Err("VarLong too big".into())
    }
    pub fn array(&mut self) -> Result<&'a [u8]> {
        let n = self.count()?;
        self.take(n)
    }
    pub fn count(&mut self) -> Result<usize> {
        let n = usize::try_from(self.var()?).map_err(|_| "Negative model count")?;
        if n > self.bytes.len() - self.at {
            return Err("Invalid model count".into());
        }
        Ok(n)
    }
    pub fn string(&mut self) -> Result<String> {
        let n = self.count()?;
        Ok(String::from_utf8_lossy(self.take(n)?).into_owned())
    }
}

pub struct Writer {
    pub bytes: Vec<u8>,
    limit: usize,
}
impl Writer {
    pub(crate) fn remaining(&self) -> usize {
        self.limit - self.bytes.len()
    }

    pub fn new(limit: usize) -> Self {
        Self {
            bytes: Vec::new(),
            limit,
        }
    }
    pub fn raw(&mut self, bytes: &[u8]) -> Result<()> {
        if bytes.len() > self.limit - self.bytes.len() {
            return Err("Native model output exceeds loading budget".into());
        }
        self.bytes.extend_from_slice(bytes);
        Ok(())
    }
    pub fn int(&mut self, n: i32) -> Result<()> {
        self.raw(&n.to_le_bytes())
    }
    pub fn float(&mut self, n: f32) -> Result<()> {
        self.int(n.to_bits() as i32)
    }
    pub fn var(&mut self, n: i32) -> Result<()> {
        let mut n = n as u32;
        while n & !127 != 0 {
            self.raw(&[(n as u8 & 127) | 128])?;
            n >>= 7;
        }
        self.raw(&[n as u8])
    }
    pub fn string(&mut self, s: &str) -> Result<()> {
        self.var(i32::try_from(s.len()).map_err(|_| "String too long")?)?;
        self.raw(s.as_bytes())
    }
    pub fn array(&mut self, bytes: &[u8]) -> Result<()> {
        self.var(i32::try_from(bytes.len()).map_err(|_| "Byte array too long")?)?;
        self.raw(bytes)
    }
    pub fn var_long(&mut self, value: i64) -> Result<()> {
        let mut value = value as u64;
        while value & !127 != 0 {
            self.raw(&[(value as u8 & 127) | 128])?;
            value >>= 7;
        }
        self.raw(&[value as u8])
    }
}
